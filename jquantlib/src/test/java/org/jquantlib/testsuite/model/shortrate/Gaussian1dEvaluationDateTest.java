/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.model.shortrate;

import static org.junit.Assert.assertEquals;

import java.util.ArrayList;
import java.util.List;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.model.shortrate.onefactormodels.gaussian1d.Gsr;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Forward and swap rates of a Gaussian one-factor model, frozen and not, while the evaluation date passes the fixing.
 * Reference: {@code migration-harness/cpp/probes/model/shortrate/gaussian1d_evaluation_date_probe.cpp}.
 */
public class Gaussian1dEvaluationDateTest {

    private static final Date FIXING = new Date(27, Month.January, 2026);

    private final Settings settings = new Settings();
    private final List<String> failures = new ArrayList<>();
    private Date savedDate;
    private boolean savedEnforcement;
    private JSONArray steps;
    private int step;
    private Gsr model;
    private Euribor6M ibor;
    private EuriborSwapIsdaFixA swap;

    @Before
    public void setUp() {
        savedDate = settings.evaluationDate().clone();
        savedEnforcement = settings.isEnforcesTodaysHistoricFixings();
    }

    @After
    public void tearDown() {
        settings.setEvaluationDate(savedDate);
        settings.setEnforcesTodaysHistoricFixings(savedEnforcement);
        IndexManager.getInstance().clearHistories();
    }

    private void step(final String name) {
        final JSONObject cpp = steps.getJSONObject(step++);
        assertEquals(cpp.getString("name"), name);
        check(name + "/forwardRate", cpp.getDouble("forwardRate"), model.forwardRate(FIXING, null, 0.0, ibor));
        check(name + "/swapRate", cpp.getDouble("swapRate"),
                model.swapRate(FIXING, new Period(5, TimeUnit.Years), null, 0.0, swap));
    }

    private void check(final String name, final double cpp, final double java) {
        if (!Tolerance.tight(java, cpp)) {
            failures.add(name + ": " + java + ", C++ " + cpp);
        }
    }

    @Test
    public void ratesOfThePastAreFixings() {
        steps = (JSONArray) ReferenceReader.load("model/shortrate/gaussian1d_evaluation_date").getCase("steps")
                .expectedRaw();
        final Date today = new Date(15, Month.January, 2026);
        settings.setEvaluationDate(today);
        settings.setEnforcesTodaysHistoricFixings(false);
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.03, new Actual365Fixed()));
        ibor = new Euribor6M(curve);
        swap = new EuriborSwapIsdaFixA(new Period(5, TimeUnit.Years), curve);
        ibor.addFixing(FIXING, 0.051);
        swap.addFixing(FIXING, 0.052);
        model = new Gsr(curve, List.of(), new double[] {0.01}, 0.02);

        step("before");
        model.freeze();
        settings.setEvaluationDate(new Date(10, Month.February, 2026));
        step("frozen");
        model.unfreeze();
        step("thawed");
        settings.setEvaluationDate(FIXING);
        step("on the fixing date");
        settings.setEnforcesTodaysHistoricFixings(true);
        step("today's fixing enforced");
        model.recalculate();
        step("recalculated");
        assertEquals(failures.toString(), 0, failures.size());
    }
}
