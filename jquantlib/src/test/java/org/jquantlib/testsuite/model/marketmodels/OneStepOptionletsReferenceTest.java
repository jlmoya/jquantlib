/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.model.marketmodels;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.Payoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.statistics.SequenceStatisticsInc;
import org.jquantlib.model.marketmodels.EvolutionDescription;
import org.jquantlib.model.marketmodels.MarketModel;
import org.jquantlib.model.marketmodels.MarketModelEvolver;
import org.jquantlib.model.marketmodels.browniangenerators.MTBrownianGeneratorFactory;
import org.jquantlib.model.marketmodels.products.MultiProductComposite;
import org.jquantlib.model.marketmodels.products.onestep.OneStepForwards;
import org.jquantlib.model.marketmodels.products.onestep.OneStepOptionlets;
import org.jquantlib.testsuite.model.marketmodels.MarketModelTestSetup.EvolverType;
import org.jquantlib.testsuite.model.marketmodels.MarketModelTestSetup.MarketModelType;
import org.jquantlib.testsuite.model.marketmodels.MarketModelTestSetup.MeasureType;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameters;

/**
 * The simulations of the one-step tests in {@link MarketModelTest}, number by number: those tests only ask for prices
 * within a few standard deviations. Reference:
 * {@code migration-harness/cpp/probes/models/marketmodels/one_step_optionlets_probe.cpp}.
 */
@RunWith(Parameterized.class)
public class OneStepOptionletsReferenceTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("models/marketmodels/one_step_optionlets");

    private final String name;
    private Date savedDate;

    public OneStepOptionletsReferenceTest(final String name) {
        this.name = name;
    }

    @Parameters(name = "{0}")
    public static List<String> cases() {
        return REFERENCE.caseNames();
    }

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(new Date(15, Month.January, 2026));
        MarketModelTestSetup.setup();
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
        MarketModelTestSetup.setup();
    }

    private static void check(final String what, final Array java, final JSONArray cpp) {
        assertEquals(cpp.length(), java.size());
        for (int i = 0; i < java.size(); i++) {
            assertTrue(what + " " + i + ": " + java.get(i) + ", C++ " + cpp.getDouble(i),
                    Tolerance.tight(java.get(i), cpp.getDouble(i)));
        }
    }

    @Test
    public void matchesCpp() {
        final JSONObject in = REFERENCE.getCase(name).inputs();
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        MarketModelTestSetup.paths_ = in.getInt("paths");

        final double[] forwards = MarketModelTestSetup.todaysForwards;
        final double[] strikes = new double[forwards.length];
        final Payoff[] payoffs = new Payoff[forwards.length];
        for (int i = 0; i < forwards.length; i++) {
            strikes[i] = forwards[i] + 0.01;
            payoffs[i] = new PlainVanillaPayoff(Option.Type.Call, forwards[i]);
        }
        final MultiProductComposite product = new MultiProductComposite();
        product.add(new OneStepForwards(MarketModelTestSetup.rateTimes, MarketModelTestSetup.accruals,
                MarketModelTestSetup.paymentTimes, strikes));
        product.add(new OneStepOptionlets(MarketModelTestSetup.rateTimes, MarketModelTestSetup.accruals,
                MarketModelTestSetup.paymentTimes, payoffs));
        product.finalizeComposite();
        final EvolutionDescription evolution = product.evolution();

        final EvolverType evolverType = EvolverType.valueOf(in.getString("evolver"));
        final MarketModel model = MarketModelTestSetup.makeMarketModel(evolverType != EvolverType.NormalPc, evolution,
                forwards.length, "Flat".equals(in.getString("model"))
                        ? MarketModelType.ExponentialCorrelationFlatVolatility
                        : MarketModelType.ExponentialCorrelationAbcdVolatility);
        final MarketModelEvolver evolver = MarketModelTestSetup.makeMarketModelEvolver(model,
                MarketModelTestSetup.makeMeasure(product, MeasureType.valueOf(in.getString("measure"))),
                new MTBrownianGeneratorFactory(MarketModelTestSetup.seed_), evolverType);
        final SequenceStatisticsInc stats = MarketModelTestSetup.simulate(evolver, product);

        check("mean", stats.mean(), cpp.getJSONArray("means"));
        check("error estimate", stats.errorEstimate(), cpp.getJSONArray("error_estimates"));
    }
}
