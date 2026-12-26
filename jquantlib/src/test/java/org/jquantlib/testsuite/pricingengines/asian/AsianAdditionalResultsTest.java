/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.testsuite.pricingengines.asian;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.asian.AnalyticDiscreteGeometricAveragePriceAsianHestonEngine;
import org.jquantlib.instruments.AverageType;
import org.jquantlib.instruments.DiscreteAveragingAsianOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.asian.TurnbullWakemanAsianEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackVarianceCurve;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What the Turnbull-Wakeman engine and the Heston engine for discrete geometric averages give next to the price,
 * against C++. The reference comes from
 * {@code migration-harness/cpp/probes/pricingengines/asian/asian_additional_results_probe.cpp}.
 */
public class AsianAdditionalResultsTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);
    private static final List<Date> FIXINGS =
            List.of(TODAY.add(30), TODAY.add(120), TODAY.add(240), TODAY.add(360));
    private static final Exercise EXERCISE = new EuropeanExercise(TODAY.add(365));

    private final ReferenceReader reference = ReferenceReader.load("pricingengines/asian/asian_additional_results");
    private final ReferenceCheck check = new ReferenceCheck();

    private Date savedDate;
    private PricingEngine turnbullWakeman;
    private PricingEngine heston;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY);
        final DayCounter dc = new Actual365Fixed();
        final Handle<Quote> spot = new Handle<Quote>(new SimpleQuote(100.0));
        final Handle<YieldTermStructure> r = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, dc));
        final Handle<YieldTermStructure> q = new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.01, dc));
        final Handle<BlackVolTermStructure> vol = new Handle<BlackVolTermStructure>(new BlackVarianceCurve(TODAY,
                new Date[] {TODAY.add(90), TODAY.add(400)}, new double[] {0.2, 0.25}, dc));
        turnbullWakeman = new TurnbullWakemanAsianEngine(new BlackScholesMertonProcess(spot, q, r, vol));
        heston = new AnalyticDiscreteGeometricAveragePriceAsianHestonEngine(
                new HestonProcess(r, q, spot, 0.04, 1.5, 0.05, 0.4, -0.6));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void additionalResults() {
        for (final String name : reference.caseNames()) {
            if (name.startsWith("error/")) {
                continue;
            }
            final JSONObject inputs = reference.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final boolean arithmetic = name.startsWith("turnbull wakeman");
            final int past = inputs.getInt("past");
            final double accumulator = arithmetic ? past == 0 ? 0.0 : 310.0 : past == 0 ? 1.0 : 1.05e6;
            final DiscreteAveragingAsianOption option = new DiscreteAveragingAsianOption(
                    arithmetic ? AverageType.Arithmetic : AverageType.Geometric, accumulator, past, FIXINGS,
                    new PlainVanillaPayoff(inputs.getBoolean("call") ? Option.Type.Call : Option.Type.Put,
                            inputs.getDouble("strike")), EXERCISE);
            option.setPricingEngine(arithmetic ? turnbullWakeman : heston);
            // One ulp in a Heston input moves the small C++ puts by 5.594e-10
            // relative without past fixings and 1.841e-10 with three.
            final boolean difference = name.startsWith("heston/put") && inputs.getDouble("strike") == 40.0;
            final double relative = difference ? (past == 0 ? 5.6e-10 : 1.85e-10) : Tolerance.TIGHT_REL;
            check.value(name, cpp.get("NPV"), relative, option::NPV);

            final JSONObject expected = cpp.getJSONObject("additional");
            final Map<String, Object> calculated = new TreeMap<>(option.additionalResults());
            check.same(name + " results", new TreeMap<>(expected.toMap()).keySet().toString(),
                    () -> calculated.keySet().toString());
            for (final String key : expected.keySet()) {
                final String what = name + " " + key;
                if (expected.get(key) instanceof JSONArray) {
                    check.values(what, expected.get(key), () -> (double[]) calculated.get(key));
                } else {
                    check.value(what, expected.get(key), () -> ((Number) calculated.get(key)).doubleValue());
                }
            }
        }
        final DiscreteAveragingAsianOption geometric = new DiscreteAveragingAsianOption(AverageType.Geometric, 1.0, 0,
                FIXINGS, new PlainVanillaPayoff(Option.Type.Call, 100.0), EXERCISE);
        geometric.setPricingEngine(turnbullWakeman);
        check.error("turnbull wakeman geometric",
                reference.getCase("error/turnbull wakeman geometric").expectedRaw(), geometric::NPV);
        check.assertNoDifference();
    }
}
