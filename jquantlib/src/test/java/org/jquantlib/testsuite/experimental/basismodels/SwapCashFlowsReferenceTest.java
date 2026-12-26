/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.basismodels;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.DoubleStream;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.basismodels.IborLegCashFlows;
import org.jquantlib.experimental.basismodels.SwapCashFlows;
import org.jquantlib.experimental.volatility.ExtendedBlackVarianceSurface;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.interpolations.factories.BackwardflatLinear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * The deterministic cash flows of an ibor leg and of a swap without a swaption around them, and a volatility surface
 * that is flat in time and linear in the strike, against C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/basismodels/swap_cash_flows_probe.cpp}.
 */
public class SwapCashFlowsReferenceTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("experimental/basismodels/swap_cash_flows");

    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    private static Handle<YieldTermStructure> flat(final double rate) {
        return new Handle<>(new FlatForward(TODAY, rate, new Actual365Fixed()));
    }

    private static double[] array(final List<Double> values) {
        return values.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private static double[] amounts(final Leg leg) {
        return leg.stream().mapToDouble(CashFlow::amount).toArray();
    }

    @Test
    public void legAndSwap() {
        final Handle<YieldTermStructure> discount = flat(0.02);
        final IborIndex euribor = new Euribor6M(flat(0.025));
        euribor.addFixing(new Date(18, Month.March, 2015), 0.024, true);
        euribor.addFixing(new Date(18, Month.March, 2013), 0.024, true);
        // the second swap has begun, the third one has no coupon that starts later
        for (final Date start : List.of(new Date(18, Month.September, 2016), new Date(20, Month.March, 2015),
                new Date(20, Month.March, 2013))) {
            final Period tenor = new Period(start.year() == 2013 ? 32 : 36, TimeUnit.Months);
            final VanillaSwap swap = new MakeVanillaSwap(tenor, euribor, 0.03).withEffectiveDate(start)
                    .withNominal(100.0).value();
            for (final boolean continuous : new boolean[] {true, false}) {
                final String name = "from " + start.serialNumber() + (continuous ? ", continuous" : ", simple");
                final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
                final IborLegCashFlows leg = new IborLegCashFlows(swap.floatingLeg(), discount, continuous);
                final SwapCashFlows both = new SwapCashFlows(swap, discount, continuous);
                check.values(name + ", leg", cpp.get("leg"), () -> amounts(leg.floatLeg()));
                check.values(name + ", leg times", cpp.get("leg times"), () -> array(leg.floatTimes()));
                check.values(name + ", leg weights", cpp.get("leg weights"), () -> array(leg.floatWeights()));
                check.values(name + ", float times", cpp.get("float times"), () -> array(both.floatTimes()));
                check.values(name + ", float weights", cpp.get("float weights"), () -> array(both.floatWeights()));
                check.values(name + ", fixed leg", cpp.get("fixed leg"), () -> amounts(both.fixedLeg()));
                check.values(name + ", fixed times", cpp.get("fixed times"), () -> array(both.fixedTimes()));
                check.values(name + ", fixed weights", cpp.get("fixed weights"), () -> array(both.fixedWeights()));
                check.values(name + ", annuity", cpp.get("annuity weights"), () -> array(both.annuityWeights()));
            }
        }
        check.assertNoDifference();
    }

    @Test
    public void defaultArguments() {
        final Handle<YieldTermStructure> discount = flat(0.02);
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("default").expectedRaw();
        final VanillaSwap swap = new MakeVanillaSwap(new Period(2, TimeUnit.Years), new Euribor6M(flat(0.025)), 0.03)
                .withEffectiveDate(new Date(18, Month.September, 2016)).withType(VanillaSwap.Type.Payer).value();
        check.values("leg weights", cpp.get("leg weights"),
                () -> array(new IborLegCashFlows(swap.floatingLeg(), discount).floatWeights()));
        check.values("fixed weights", cpp.get("fixed weights"),
                () -> array(new SwapCashFlows(swap, discount).fixedWeights()));
        check.same("sizes", cpp.get("sizes").toString(), () -> new JSONArray(new int[] {
                new IborLegCashFlows().floatLeg().size(), new IborLegCashFlows().floatTimes().size(),
                new SwapCashFlows().fixedLeg().size(), new SwapCashFlows().annuityWeights().size()}).toString());
        check.assertNoDifference();
    }

    @Test
    public void flatInTimeAndLinearInTheStrike() {
        final List<Handle<Quote>> vols = new ArrayList<>();
        for (final double v : new double[] {0.20, 0.21, 0.22, 0.18, 0.19, 0.20, 0.17, 0.175, 0.185}) {
            vols.add(new Handle<>(new SimpleQuote(v)));
        }
        final ExtendedBlackVarianceSurface surface = new ExtendedBlackVarianceSurface(TODAY, new NullCalendar(),
                new Date[] {TODAY.add(100), TODAY.add(200), TODAY.add(400)}, new double[] {90.0, 100.0, 115.0}, vols,
                new Actual365Fixed());
        surface.setInterpolation(new BackwardflatLinear());
        final JSONObject cpp =
                (JSONObject) REFERENCE.getCase("flat in time, linear in the strike").expectedRaw();
        check.values("variances", cpp.get("variances"),
                () -> DoubleStream.of(0.1, 0.3, 100.0 / 365.0, 0.9, 400.0 / 365.0)
                        .flatMap(t -> DoubleStream.of(90.0, 97.0, 108.0, 115.0)
                                .map(k -> surface.blackVariance(t, k)))
                        .toArray());
        check.assertNoDifference();
    }
}
