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

package org.jquantlib.testsuite.pricingengines.quanto;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.barrieroption.DoubleBarrierType;
import org.jquantlib.experimental.barrieroption.QuantoDoubleBarrierOption;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.ForwardVanillaOption;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.QuantoBarrierOption;
import org.jquantlib.instruments.QuantoForwardVanillaOption;
import org.jquantlib.instruments.QuantoVanillaOption;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.forward.ForwardPerformanceVanillaEngine;
import org.jquantlib.pricingengines.forward.ForwardVanillaEngine;
import org.jquantlib.pricingengines.quanto.QuantoBarrierEngine;
import org.jquantlib.pricingengines.quanto.QuantoDoubleBarrierEngine;
import org.jquantlib.pricingengines.quanto.QuantoForwardPerformanceVanillaEngine;
import org.jquantlib.pricingengines.quanto.QuantoForwardVanillaEngine;
import org.jquantlib.pricingengines.quanto.QuantoVanillaEngine;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.BlackConstantVol;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.function.DoubleSupplier;

/** Every result of the quanto and forward engines, given or refused, against C++. */
public class QuantoResultsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/quanto/quanto_results");
    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceCheck check = new ReferenceCheck();
    private final DayCounter dc = new Actual365Fixed();
    private final SimpleQuote spot = new SimpleQuote(100.0);
    private final Exercise exercise = new EuropeanExercise(TODAY.add(182));
    private Date savedDate;
    private GeneralizedBlackScholesProcess process;
    private Handle<YieldTermStructure> foreign;
    private Handle<BlackVolTermStructure> exchangeRateVol;
    private Handle<Quote> correlation;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(TODAY.clone());
        process = new BlackScholesMertonProcess(new Handle<Quote>(spot), rate(0.04), rate(0.08), vol(0.2));
        foreign = rate(0.05);
        exchangeRateVol = vol(0.1);
        correlation = new Handle<>(new SimpleQuote(0.3));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private Handle<YieldTermStructure> rate(final double rate) {
        return new Handle<>(new FlatForward(TODAY, rate, dc));
    }

    private Handle<BlackVolTermStructure> vol(final double vol) {
        return new Handle<>(new BlackConstantVol(TODAY, new NullCalendar(), vol, dc));
    }

    private void compare(final String name, final Object expected, final DoubleSupplier calculated) {
        if (expected instanceof String) {
            check.error(name, expected, calculated::getAsDouble);
        } else {
            check.value(name, expected, calculated);
        }
    }

    private JSONObject results(final String name, final OneAssetOption option, final PricingEngine engine) {
        option.setPricingEngine(engine);
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        compare(name + " NPV", cpp.get("NPV"), option::NPV);
        compare(name + " delta", cpp.get("delta"), option::delta);
        compare(name + " deltaForward", cpp.get("deltaForward"), option::deltaForward);
        compare(name + " elasticity", cpp.get("elasticity"), option::elasticity);
        compare(name + " gamma", cpp.get("gamma"), option::gamma);
        compare(name + " theta", cpp.get("theta"), option::theta);
        compare(name + " thetaPerDay", cpp.get("thetaPerDay"), option::thetaPerDay);
        compare(name + " vega", cpp.get("vega"), option::vega);
        compare(name + " rho", cpp.get("rho"), option::rho);
        compare(name + " dividendRho", cpp.get("dividendRho"), option::dividendRho);
        compare(name + " strikeSensitivity", cpp.get("strikeSensitivity"), option::strikeSensitivity);
        compare(name + " itmCashProbability", cpp.get("itmCashProbability"), option::itmCashProbability);
        check.same(name + " number of additional results", cpp.getJSONArray("additional").length(),
                () -> option.additionalResults().size());
        return cpp;
    }

    private void quanto(final String name, final JSONObject cpp, final DoubleSupplier qvega, final DoubleSupplier qrho,
            final DoubleSupplier qlambda) {
        compare(name + " qvega", cpp.get("qvega"), qvega);
        compare(name + " qrho", cpp.get("qrho"), qrho);
        compare(name + " qlambda", cpp.get("qlambda"), qlambda);
    }

    @Test
    public void everyResult() {
        final Date reset = TODAY.add(60);
        for (final Option.Type type : new Option.Type[] {Option.Type.Call, Option.Type.Put}) {
            final String kind = type == Option.Type.Call ? "/call" : "/put";
            final PlainVanillaPayoff payoff = new PlainVanillaPayoff(type, 102.0);

            final QuantoVanillaOption vanilla = new QuantoVanillaOption(payoff, exercise);
            quanto("vanilla" + kind, results("vanilla" + kind, vanilla,
                            new QuantoVanillaEngine(process, foreign, exchangeRateVol, correlation)),
                    vanilla::qvega, vanilla::qrho, vanilla::qlambda);

            final QuantoBarrierOption barrier =
                    new QuantoBarrierOption(BarrierType.DownOut, 85.0, 1.0, payoff, exercise);
            quanto("barrier" + kind, results("barrier" + kind, barrier,
                            new QuantoBarrierEngine(process, foreign, exchangeRateVol, correlation)),
                    barrier::qvega, barrier::qrho, barrier::qlambda);

            final QuantoDoubleBarrierOption doubleBarrier = new QuantoDoubleBarrierOption(DoubleBarrierType.KnockOut,
                    80.0, 130.0, 0.0, payoff, exercise);
            quanto("double barrier" + kind, results("double barrier" + kind, doubleBarrier,
                            new QuantoDoubleBarrierEngine(process, foreign, exchangeRateVol, correlation)),
                    doubleBarrier::qvega, doubleBarrier::qrho, doubleBarrier::qlambda);

            final QuantoForwardVanillaOption forward =
                    new QuantoForwardVanillaOption(1.05, reset, payoff, exercise);
            quanto("forward" + kind, results("forward" + kind, forward,
                            new QuantoForwardVanillaEngine(process, foreign, exchangeRateVol, correlation)),
                    forward::qvega, forward::qrho, forward::qlambda);
            quanto("performance" + kind, results("performance" + kind, forward,
                            new QuantoForwardPerformanceVanillaEngine(process, foreign, exchangeRateVol, correlation)),
                    forward::qvega, forward::qrho, forward::qlambda);

            final ForwardVanillaOption plain = new ForwardVanillaOption(1.05, reset, payoff, exercise);
            results("plain forward" + kind, plain, new ForwardVanillaEngine(process));
            results("plain performance" + kind, plain, new ForwardPerformanceVanillaEngine(process));
        }
        check.assertNoDifference();
    }

    private double forward(final double moneyness, final Date reset) {
        final ForwardVanillaOption option = new ForwardVanillaOption(moneyness, reset,
                new PlainVanillaPayoff(Option.Type.Call, 102.0), exercise);
        option.setPricingEngine(new ForwardVanillaEngine(process));
        return option.NPV();
    }

    @Test
    public void refusals() {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase("refusals").expectedRaw();
        final Date reset = TODAY.add(60);
        compare("null moneyness", cpp.get("forward, null moneyness"), () -> forward(Constants.NULL_REAL, reset));
        compare("zero moneyness", cpp.get("forward, zero moneyness"), () -> forward(0.0, reset));
        compare("null date", cpp.get("forward, null date"), () -> forward(1.05, new Date()));
        compare("past date", cpp.get("forward, past date"), () -> forward(1.05, TODAY.sub(1)));
        compare("late date", cpp.get("forward, late date"), () -> forward(1.05, TODAY.add(182)));
        spot.setValue(0.0);
        compare("forward, no spot", cpp.get("forward, no spot"), () -> forward(1.05, reset));
        final QuantoVanillaOption option =
                new QuantoVanillaOption(new PlainVanillaPayoff(Option.Type.Call, 102.0), exercise);
        option.setPricingEngine(new QuantoVanillaEngine(process, foreign, exchangeRateVol, correlation));
        compare("quanto, no spot", cpp.get("quanto, no spot"), option::NPV);
        check.assertNoDifference();
    }
}
