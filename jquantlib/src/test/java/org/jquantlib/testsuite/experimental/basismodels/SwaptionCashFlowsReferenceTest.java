package org.jquantlib.testsuite.experimental.basismodels;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.basismodels.SwaptionCashFlows;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.ibor.Estr;
import org.jquantlib.instruments.MakeOIS;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.Test;

/**
 * The cash flows of swaptions on a swap with an Ibor index and on an overnight indexed swap. Reference:
 * {@code migration-harness/cpp/probes/experimental/swaption_cash_flows_probe.cpp}.
 */
public class SwaptionCashFlowsReferenceTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final ReferenceReader reference = ReferenceReader.load("experimental/swaption_cash_flows");
    private final Set<String> compared = new HashSet<>();

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<YieldTermStructure>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static double[] array(final List<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private void compare(final String name, final Swaption swaption, final Handle<YieldTermStructure> discount) {
        for (final boolean continuous : new boolean[] {true, false}) {
            final String full = name + (continuous ? ", continuous" : ", simple");
            compared.add(full);
            final JSONObject cpp = (JSONObject) reference.getCase(full).expectedRaw();
            final SwaptionCashFlows c = new SwaptionCashFlows(swaption, discount, continuous);
            check.values(full + ", float times", cpp.get("float times"), () -> array(c.floatTimes()));
            check.values(full + ", float weights", cpp.get("float weights"), () -> array(c.floatWeights()));
            check.values(full + ", fixed times", cpp.get("fixed times"), () -> array(c.fixedTimes()));
            check.values(full + ", fixed weights", cpp.get("fixed weights"), () -> array(c.fixedWeights()));
            check.values(full + ", annuity weights", cpp.get("annuity weights"), () -> array(c.annuityWeights()));
            check.values(full + ", exercise times", cpp.get("exercise times"), () -> array(c.exerciseTimes()));
        }
    }

    @Test
    public void matchesCpp() {
        new Settings().setEvaluationDate(TODAY);
        final Handle<YieldTermStructure> forecast = flat(0.025), discount = flat(0.02);
        final Period tenor = new Period(3, TimeUnit.Years);
        // the second swap has begun: only the coupons that start later count
        for (final Date start : List.of(new Date(18, Month.September, 2016), new Date(20, Month.March, 2015))) {
            final Date[] dates = {new Date(10, Month.September, 2015), new Date(14, Month.September, 2016),
                    new Date(14, Month.September, 2017)};
            final Exercise european = new EuropeanExercise(dates[1]);
            final Exercise bermudan = new BermudanExercise(dates);
            final String from = "from " + start.serialNumber();
            compare("vanilla " + from, new Swaption(new MakeVanillaSwap(tenor, new Euribor6M(forecast), 0.03)
                    .withEffectiveDate(start).withNominal(100.0).value(), european), discount);
            compare("overnight " + from, new Swaption(new MakeOIS(tenor, new Estr(forecast), 0.03)
                    .withEffectiveDate(start).withNominal(100.0).withPaymentLag(2).value(), bermudan), discount);
        }
        check.same("cases", new HashSet<>(reference.caseNames()), () -> compared);
        check.assertNoDifference();
    }
}
