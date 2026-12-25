/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.instruments.CompositeInstrument;
import org.jquantlib.instruments.Swap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.pricingengines.swap.DiscountingSwapEngine;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.util.ObservableSettings;
import org.jquantlib.util.Observer;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * What a swap says about its legs, the checks of their number, and deep updates while notifications are off. Reference:
 * {@code migration-harness/cpp/probes/instruments/swap_legs_probe.cpp}.
 */
public class SwapLegsReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/swap_legs");
    private static final Date TODAY = new Date(15, Month.May, 2026);

    private final Settings settings = new Settings();
    private final List<String> failures = new ArrayList<>();
    private Date savedDate;
    private RelinkableHandle<YieldTermStructure> curve;
    private Flow flow;
    private List<Leg> legs;
    private Swap swap;

    private static class Flow extends SimpleCashFlow implements Observer {
        private int deepUpdates;

        Flow(final double amount, final Date date) {
            super(amount, date);
        }

        @Override
        public void update() {
            notifyObservers();
        }

        @Override
        public void deepUpdate() {
            deepUpdates++;
        }
    }

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
        settings.setEvaluationDate(TODAY.clone());
        curve = new RelinkableHandle<>(new FlatForward(TODAY, 0.03, new Actual365Fixed()));
        flow = new Flow(70.0, new Date(15, Month.November, 2026));
        legs = new ArrayList<>(Arrays.asList(new Leg(), new Leg(), new Leg()));
        legs.get(0).add(flow);
        legs.get(0).add(new SimpleCashFlow(30.0, new Date(15, Month.May, 2027)));
        legs.get(1).add(new SimpleCashFlow(80.0, new Date(1, Month.June, 2026)));
        legs.get(2).add(new SimpleCashFlow(40.0, new Date(15, Month.November, 2027)));
        swap = new Swap(legs, new boolean[] {true, false, true});
        swap.setPricingEngine(new DiscountingSwapEngine(curve));
    }

    @After
    public void tearDown() {
        ObservableSettings.instance().enableUpdates();
        settings.setEvaluationDate(savedDate);
    }

    private void check(final String name, final Object expected, final Supplier<Object> f) {
        Object actual;
        try {
            actual = f.get();
        } catch (final LibraryException e) {
            actual = "error";
        } catch (final RuntimeException e) {
            actual = e.toString();
        }
        final boolean equal = expected instanceof Number && actual instanceof Number
                ? Tolerance.tight(((Number) actual).doubleValue(), ((Number) expected).doubleValue())
                : expected.equals(actual);
        if (!equal) {
            failures.add(name + ": " + actual + ", C++ " + expected);
        }
    }

    @Test
    public void legs() {
        final JSONObject e = (JSONObject) REFERENCE.getCase("legs").expectedRaw();
        legs.get(1).clear();
        final List<Leg> own = swap.legs();
        check("numberOfLegs", e.get("numberOfLegs"), swap::numberOfLegs);
        for (int i = 0; i < 4; i++) {
            final int j = i;
            if (j < 3) {
                check("size of leg " + j, e.getJSONArray("sizes").get(j), () -> swap.leg(j).size());
                check("legs()", e.getJSONArray("sizes").get(j), () -> own.get(j).size());
            }
            check("payer of leg " + j, e.getJSONArray("payer").get(j), () -> swap.payer(j));
            check("NPV of leg " + j, e.getJSONArray("legNPV").get(j), () -> swap.legNPV(j));
        }
        final Swap two = new Swap(swap.leg(0), swap.leg(1));
        check("two legs", e.get("twoLegs"), two::numberOfLegs);
        check("first of two", e.getJSONArray("twoLegsPayer").get(0), () -> two.payer(0));
        check("second of two", e.getJSONArray("twoLegsPayer").get(1), () -> two.payer(1));
        check("fewer payers", e.get("fewerPayers"), () -> new Swap(legs, new boolean[] {true, false}));
        check("more payers", e.get("morePayers"), () -> new Swap(legs, new boolean[] {true, false, true, false}));
        check("start date without legs", e.get("startDateWithoutLegs"),
                () -> new Swap(new ArrayList<>(), new boolean[0]).startDate());
        assertEquals(failures.size() + " differences: " + failures, 0, failures.size());
    }

    @Test
    public void deepUpdate() {
        final CompositeInstrument composite = new CompositeInstrument();
        composite.add(swap, 2.0);
        final List<Runnable> steps = Arrays.asList(() -> { }, () -> {
            ObservableSettings.instance().disableUpdates(false);
            curve.linkTo(new FlatForward(TODAY, 0.05, new Actual365Fixed()));
        }, composite::update, composite::deepUpdate,
                () -> curve.linkTo(new FlatForward(TODAY, 0.01, new Actual365Fixed())), swap::deepUpdate);
        final JSONArray expected = REFERENCE.getCase("deepUpdate").expectedArray();
        assertEquals(steps.size(), expected.length());
        for (int i = 0; i < steps.size(); i++) {
            final JSONObject e = expected.getJSONObject(i);
            steps.get(i).run();
            final String name = e.getString("step") + "/";
            check(name + "swap", e.get("swap"), swap::NPV);
            check(name + "composite", e.get("composite"), composite::NPV);
            check(name + "deepUpdates", e.get("deepUpdates"), () -> flow.deepUpdates);
        }
        assertEquals(failures.size() + " differences: " + failures, 0, failures.size());
    }
}
