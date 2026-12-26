/*
 Copyright (C) 2008 Richard Gomes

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

/*
 Copyright (C) 2003, 2004 Ferdinando Ametrano
 Copyright (C) 2005 StatPro Italia srl
 Copyright (C) 2005 Joseph Wang

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

/**
 *
 * Ported from
 * <ul>
 * <li>test-suite/americanoption.cpp</li>
 * </ul>
 *
 * @author <Richard Gomes>
 *
 */

package org.jquantlib.testsuite.instruments;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.FixedDividend;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.exercise.AmericanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.DividendSchedule;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.randomnumbers.InverseCumulativeRng;
import org.jquantlib.math.randomnumbers.MersenneTwisterUniformRng;
import org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc;
import org.jquantlib.pricingengines.AnalyticEuropeanEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.vanilla.BaroneAdesiWhaleyApproximationEngine;
import org.jquantlib.pricingengines.vanilla.BjerksundStenslandApproximationEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesShoutEngine;
import org.jquantlib.pricingengines.vanilla.FdBlackScholesVanillaEngine;
import org.jquantlib.pricingengines.vanilla.JuQuadraticApproximationEngine;
import org.jquantlib.pricingengines.vanilla.QdFpAmericanEngine;
import org.jquantlib.pricingengines.vanilla.QdPlusAmericanEngine;
import org.jquantlib.pricingengines.vanilla.finitedifferences.FDAmericanEngine;
import org.jquantlib.pricingengines.vanilla.finitedifferences.FDShoutEngine;
import org.jquantlib.pricingengines.vanilla.qdfp.QdFpGaussLobattoScheme;
import org.jquantlib.pricingengines.vanilla.qdfp.QdFpLegendreScheme;
import org.jquantlib.pricingengines.vanilla.qdfp.QdFpLegendreTanhSinhScheme;
import org.jquantlib.processes.BlackScholesMertonProcess;
import org.jquantlib.processes.GeneralizedBlackScholesProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.BlackVolTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.testsuite.util.CppEvaluationDate;
import org.jquantlib.testsuite.util.Utilities;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.junit.Rule;
import org.junit.Test;

public class AmericanOptionTest {

    public AmericanOptionTest() {
        QL.info("::::: " + this.getClass().getSimpleName() + " :::::");
    }

    /** One row of the C++ tables: the option, the market and the expected value. */
    private record OptionData(Option.Type type, double strike, double s, double q, double r, double t, double v,
            double result) {
        @Override
        public String toString() {
            return type + " at " + strike + ", spot " + s + ", q " + q + ", r " + r + ", t " + t + ", volatility " + v;
        }
    }

    /** Spot, dividend yield, rate and volatility that can be moved, and the process on them. */
    private static final class Market {
        private final SimpleQuote spot = new SimpleQuote(0.0);
        private final SimpleQuote qRate = new SimpleQuote(0.0);
        private final SimpleQuote rRate = new SimpleQuote(0.0);
        private final SimpleQuote vol = new SimpleQuote(0.0);
        private final BlackScholesMertonProcess process;

        private Market(final Date today, final DayCounter dc) {
            process = new BlackScholesMertonProcess(new Handle<Quote>(spot),
                    new Handle<YieldTermStructure>(Utilities.flatRate(today, qRate, dc)),
                    new Handle<YieldTermStructure>(Utilities.flatRate(today, rRate, dc)),
                    new Handle<BlackVolTermStructure>(Utilities.flatVol(today, vol, dc)));
        }

        private void set(final double s, final double q, final double r, final double v) {
            spot.setValue(s);
            qRate.setValue(q);
            rRate.setValue(r);
            vol.setValue(v);
        }
    }

    @Rule
    public final CppEvaluationDate evaluationDate = new CppEvaluationDate();

    private static Date today() {
        return new Settings().evaluationDate().clone();
    }

    private static BlackScholesMertonProcess process(final Date today, final double spot, final double q,
            final double r, final double vol, final DayCounter dc) {
        final Market market = new Market(today, dc);
        market.set(spot, q, r, vol);
        return market.process;
    }

    private static VanillaOption option(final OptionData data, final Date today) {
        final int days = (int) Math.round(data.t * 360);
        return new VanillaOption(new PlainVanillaPayoff(data.type, data.strike),
                new AmericanExercise(today, today.add(days)));
    }

    private static void checkValues(final OptionData[] values, final double tolerance,
            final Function<GeneralizedBlackScholesProcess, PricingEngine> engine) {
        final Date today = today();
        final Market market = new Market(today, new Actual360());
        for (final OptionData data : values) {
            market.set(data.s, data.q, data.r, data.v);
            final VanillaOption option = option(data, today);
            option.setPricingEngine(engine.apply(market.process));
            assertEquals("value, " + data, data.result, option.NPV(), tolerance);
        }
    }

    @Test
    public void testBaroneAdesiWhaleyValues() {
        QL.info("Testing Barone-Adesi and Whaley approximation for American options...");

        // "Option pricing formulas", E.G. Haug, McGraw-Hill 1998, page 24. These values were replicated only up to the
        // second digit by the VB code provided by Haug, which was used as base for the C++ implementation
        final OptionData[] values = {
            //             type,          strike,   spot,    q,    r,    t,  vol,   value
            new OptionData(Option.Type.Call, 100.00, 90.00, 0.10, 0.10, 0.10, 0.15, 0.0206),
            new OptionData(Option.Type.Call, 100.00, 100.00, 0.10, 0.10, 0.10, 0.15, 1.8771),
            new OptionData(Option.Type.Call, 100.00, 110.00, 0.10, 0.10, 0.10, 0.15, 10.0089),
            new OptionData(Option.Type.Call, 100.00, 90.00, 0.10, 0.10, 0.10, 0.25, 0.3159),
            new OptionData(Option.Type.Call, 100.00, 100.00, 0.10, 0.10, 0.10, 0.25, 3.1280),
            new OptionData(Option.Type.Call, 100.00, 110.00, 0.10, 0.10, 0.10, 0.25, 10.3919),
            new OptionData(Option.Type.Call, 100.00, 90.00, 0.10, 0.10, 0.10, 0.35, 0.9495),
            new OptionData(Option.Type.Call, 100.00, 100.00, 0.10, 0.10, 0.10, 0.35, 4.3777),
            new OptionData(Option.Type.Call, 100.00, 110.00, 0.10, 0.10, 0.10, 0.35, 11.1679),
            new OptionData(Option.Type.Call, 100.00, 90.00, 0.10, 0.10, 0.50, 0.15, 0.8208),
            new OptionData(Option.Type.Call, 100.00, 100.00, 0.10, 0.10, 0.50, 0.15, 4.0842),
            new OptionData(Option.Type.Call, 100.00, 110.00, 0.10, 0.10, 0.50, 0.15, 10.8087),
            new OptionData(Option.Type.Call, 100.00, 90.00, 0.10, 0.10, 0.50, 0.25, 2.7437),
            new OptionData(Option.Type.Call, 100.00, 100.00, 0.10, 0.10, 0.50, 0.25, 6.8015),
            new OptionData(Option.Type.Call, 100.00, 110.00, 0.10, 0.10, 0.50, 0.25, 13.0170),
            new OptionData(Option.Type.Call, 100.00, 90.00, 0.10, 0.10, 0.50, 0.35, 5.0063),
            new OptionData(Option.Type.Call, 100.00, 100.00, 0.10, 0.10, 0.50, 0.35, 9.5106),
            new OptionData(Option.Type.Call, 100.00, 110.00, 0.10, 0.10, 0.50, 0.35, 15.5689),
            new OptionData(Option.Type.Put, 100.00, 90.00, 0.10, 0.10, 0.10, 0.15, 10.0000),
            new OptionData(Option.Type.Put, 100.00, 100.00, 0.10, 0.10, 0.10, 0.15, 1.8770),
            new OptionData(Option.Type.Put, 100.00, 110.00, 0.10, 0.10, 0.10, 0.15, 0.0410),
            new OptionData(Option.Type.Put, 100.00, 90.00, 0.10, 0.10, 0.10, 0.25, 10.2533),
            new OptionData(Option.Type.Put, 100.00, 100.00, 0.10, 0.10, 0.10, 0.25, 3.1277),
            new OptionData(Option.Type.Put, 100.00, 110.00, 0.10, 0.10, 0.10, 0.25, 0.4562),
            new OptionData(Option.Type.Put, 100.00, 90.00, 0.10, 0.10, 0.10, 0.35, 10.8787),
            new OptionData(Option.Type.Put, 100.00, 100.00, 0.10, 0.10, 0.10, 0.35, 4.3777),
            new OptionData(Option.Type.Put, 100.00, 110.00, 0.10, 0.10, 0.10, 0.35, 1.2402),
            new OptionData(Option.Type.Put, 100.00, 90.00, 0.10, 0.10, 0.50, 0.15, 10.5595),
            new OptionData(Option.Type.Put, 100.00, 100.00, 0.10, 0.10, 0.50, 0.15, 4.0842),
            new OptionData(Option.Type.Put, 100.00, 110.00, 0.10, 0.10, 0.50, 0.15, 1.0822),
            new OptionData(Option.Type.Put, 100.00, 90.00, 0.10, 0.10, 0.50, 0.25, 12.4419),
            new OptionData(Option.Type.Put, 100.00, 100.00, 0.10, 0.10, 0.50, 0.25, 6.8014),
            new OptionData(Option.Type.Put, 100.00, 110.00, 0.10, 0.10, 0.50, 0.25, 3.3226),
            new OptionData(Option.Type.Put, 100.00, 90.00, 0.10, 0.10, 0.50, 0.35, 14.6945),
            new OptionData(Option.Type.Put, 100.00, 100.00, 0.10, 0.10, 0.50, 0.35, 9.5104),
            new OptionData(Option.Type.Put, 100.00, 110.00, 0.10, 0.10, 0.50, 0.35, 5.8823),
            new OptionData(Option.Type.Put, 100.00, 100.00, 0.00, 0.00, 0.50, 0.15, 4.2294)
        };
        checkValues(values, 3.0e-3, BaroneAdesiWhaleyApproximationEngine::new);
    }

    @Test
    public void testBjerksundStenslandValues() {
        QL.info("Testing Bjerksund and Stensland approximation for American options...");

        final OptionData[] values = {
            //             type,          strike,   spot,    q,    r,    t,  vol,   value
            // from "Option pricing formulas", Haug, McGraw-Hill 1998, pag 27
            new OptionData(Option.Type.Call, 40.00, 42.00, 0.08, 0.04, 0.75, 0.35, 5.2704),
            // from "Option pricing formulas", Haug, McGraw-Hill 1998, VBA code
            new OptionData(Option.Type.Put, 40.00, 36.00, 0.00, 0.06, 1.00, 0.20, 4.4531),
            // ATM option with very small volatility, reference value taken from R
            new OptionData(Option.Type.Call, 100, 100, 0.05, 0.05, 1.0, 0.0021, 0.08032314),
            // ATM option with very small volatility,
            // reference value taken from Barone-Adesi and Whaley Approximation
            new OptionData(Option.Type.Call, 100, 100, 0.05, 0.05, 1.0, 0.0001, 0.003860656),
            new OptionData(Option.Type.Call, 100, 99.99, 0.05, 0.05, 1.0, 0.0001, 0.00081),
            // ITM option with a very small volatility
            new OptionData(Option.Type.Call, 100, 110, 0.05, 0.05, 1.0, 0.0001, 10.0),
            new OptionData(Option.Type.Put, 110, 100, 0.05, 0.05, 1.0, 0.0001, 10.0),
            // ATM option with a very large volatility
            new OptionData(Option.Type.Put, 100, 110, 0.05, 0.05, 1.0, 10, 95.12289)
        };
        checkValues(values, 5.0e-5, BjerksundStenslandApproximationEngine::new);
    }

    /** "An Approximate Formula for Pricing American Options", Ju, N., Journal of Derivatives, Winter 1999. */
    private static final OptionData[] JU_VALUES = {
        //             type,         strike,    spot,    q,    r,        t,     vol,   value
        // These values are from Exhibit 3 - Short dated Put Options
        new OptionData(Option.Type.Put, 35.00, 40.00, 0.0, 0.0488, 0.0833, 0.2, 0.006),
        new OptionData(Option.Type.Put, 35.00, 40.00, 0.0, 0.0488, 0.3333, 0.2, 0.201),
        new OptionData(Option.Type.Put, 35.00, 40.00, 0.0, 0.0488, 0.5833, 0.2, 0.433),
        new OptionData(Option.Type.Put, 40.00, 40.00, 0.0, 0.0488, 0.0833, 0.2, 0.851),
        new OptionData(Option.Type.Put, 40.00, 40.00, 0.0, 0.0488, 0.3333, 0.2, 1.576),
        new OptionData(Option.Type.Put, 40.00, 40.00, 0.0, 0.0488, 0.5833, 0.2, 1.984),
        new OptionData(Option.Type.Put, 45.00, 40.00, 0.0, 0.0488, 0.0833, 0.2, 5.000),
        new OptionData(Option.Type.Put, 45.00, 40.00, 0.0, 0.0488, 0.3333, 0.2, 5.084),
        new OptionData(Option.Type.Put, 45.00, 40.00, 0.0, 0.0488, 0.5833, 0.2, 5.260),
        new OptionData(Option.Type.Put, 35.00, 40.00, 0.0, 0.0488, 0.0833, 0.3, 0.078),
        new OptionData(Option.Type.Put, 35.00, 40.00, 0.0, 0.0488, 0.3333, 0.3, 0.697),
        new OptionData(Option.Type.Put, 35.00, 40.00, 0.0, 0.0488, 0.5833, 0.3, 1.218),
        new OptionData(Option.Type.Put, 40.00, 40.00, 0.0, 0.0488, 0.0833, 0.3, 1.309),
        new OptionData(Option.Type.Put, 40.00, 40.00, 0.0, 0.0488, 0.3333, 0.3, 2.477),
        new OptionData(Option.Type.Put, 40.00, 40.00, 0.0, 0.0488, 0.5833, 0.3, 3.161),
        new OptionData(Option.Type.Put, 45.00, 40.00, 0.0, 0.0488, 0.0833, 0.3, 5.059),
        new OptionData(Option.Type.Put, 45.00, 40.00, 0.0, 0.0488, 0.3333, 0.3, 5.699),
        new OptionData(Option.Type.Put, 45.00, 40.00, 0.0, 0.0488, 0.5833, 0.3, 6.231),
        new OptionData(Option.Type.Put, 35.00, 40.00, 0.0, 0.0488, 0.0833, 0.4, 0.247),
        new OptionData(Option.Type.Put, 35.00, 40.00, 0.0, 0.0488, 0.3333, 0.4, 1.344),
        new OptionData(Option.Type.Put, 35.00, 40.00, 0.0, 0.0488, 0.5833, 0.4, 2.150),
        new OptionData(Option.Type.Put, 40.00, 40.00, 0.0, 0.0488, 0.0833, 0.4, 1.767),
        new OptionData(Option.Type.Put, 40.00, 40.00, 0.0, 0.0488, 0.3333, 0.4, 3.381),
        new OptionData(Option.Type.Put, 40.00, 40.00, 0.0, 0.0488, 0.5833, 0.4, 4.342),
        new OptionData(Option.Type.Put, 45.00, 40.00, 0.0, 0.0488, 0.0833, 0.4, 5.288),
        new OptionData(Option.Type.Put, 45.00, 40.00, 0.0, 0.0488, 0.3333, 0.4, 6.501),
        new OptionData(Option.Type.Put, 45.00, 40.00, 0.0, 0.0488, 0.5833, 0.4, 7.367),
    // Type in Exhibits 4 and 5 if you have some spare time ;-)
        // values from Exhibit 6 - Long dated Call Options with dividends
        new OptionData(Option.Type.Call, 100.00, 80.00, 0.07, 0.03, 3.0, 0.2, 2.605),
        new OptionData(Option.Type.Call, 100.00, 90.00, 0.07, 0.03, 3.0, 0.2, 5.182),
        new OptionData(Option.Type.Call, 100.00, 100.00, 0.07, 0.03, 3.0, 0.2, 9.065),
        new OptionData(Option.Type.Call, 100.00, 110.00, 0.07, 0.03, 3.0, 0.2, 14.430),
        new OptionData(Option.Type.Call, 100.00, 120.00, 0.07, 0.03, 3.0, 0.2, 21.398),
        new OptionData(Option.Type.Call, 100.00, 80.00, 0.07, 0.03, 3.0, 0.4, 11.336),
        new OptionData(Option.Type.Call, 100.00, 90.00, 0.07, 0.03, 3.0, 0.4, 15.711),
        new OptionData(Option.Type.Call, 100.00, 100.00, 0.07, 0.03, 3.0, 0.4, 20.760),
        new OptionData(Option.Type.Call, 100.00, 110.00, 0.07, 0.03, 3.0, 0.4, 26.440),
        new OptionData(Option.Type.Call, 100.00, 120.00, 0.07, 0.03, 3.0, 0.4, 32.709),
        new OptionData(Option.Type.Call, 100.00, 80.00, 0.07, 0.00001, 3.0, 0.3, 5.552),
        new OptionData(Option.Type.Call, 100.00, 90.00, 0.07, 0.00001, 3.0, 0.3, 8.868),
        new OptionData(Option.Type.Call, 100.00, 100.00, 0.07, 0.00001, 3.0, 0.3, 13.158),
        new OptionData(Option.Type.Call, 100.00, 110.00, 0.07, 0.00001, 3.0, 0.3, 18.458),
        new OptionData(Option.Type.Call, 100.00, 120.00, 0.07, 0.00001, 3.0, 0.3, 24.786),
        new OptionData(Option.Type.Call, 100.00, 80.00, 0.03, 0.07, 3.0, 0.3, 12.177),
        new OptionData(Option.Type.Call, 100.00, 90.00, 0.03, 0.07, 3.0, 0.3, 17.411),
        new OptionData(Option.Type.Call, 100.00, 100.00, 0.03, 0.07, 3.0, 0.3, 23.402),
        new OptionData(Option.Type.Call, 100.00, 110.00, 0.03, 0.07, 3.0, 0.3, 30.028),
        new OptionData(Option.Type.Call, 100.00, 120.00, 0.03, 0.07, 3.0, 0.3, 37.177)
    };

    @Test
    public void testJuValues() {
        QL.info("Testing Ju approximation for American options...");
        checkValues(JU_VALUES, 1.0e-3, JuQuadraticApproximationEngine::new);
    }

    /** C++ americanoption.cpp:184-245: such a put is not exercised early, so it has the European value. */
    @Test
    public void testBaroneAdesiWhaleyValuesAtNonPositiveRate() {
        QL.info("Testing Barone-Adesi and Whaley approximation for American puts at non-positive risk-free rates...");

        final Date today = new Date(19, Month.August, 2026);
        new Settings().setEvaluationDate(today);
        final Market market = new Market(today, new Actual360());
        final Date maturity = today.add(new Period(1, TimeUnit.Years));
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 100.0);

        for (final double r : new double[] { 0.0, -1.0e-10, -0.05 }) {
            for (final double q : new double[] { 0.0, 0.04 }) {
                for (final double s : new double[] { 70.0, 85.0, 100.0, 115.0, 130.0 }) {
                    market.set(s, q, r, 0.30);
                    final VanillaOption reference = new VanillaOption(payoff, new EuropeanExercise(maturity));
                    reference.setPricingEngine(new AnalyticEuropeanEngine(market.process));
                    final VanillaOption option = new VanillaOption(payoff, new AmericanExercise(today, maturity));
                    option.setPricingEngine(new BaroneAdesiWhaleyApproximationEngine(market.process));
                    assertTight("spot " + s + ", q " + q + ", r " + r, reference.NPV(), option.NPV(), 1.0e-6);
                }
            }
        }
    }

    /** C++ americanoption.cpp:438-496: the value without interest is the limit of those with little interest. */
    @Test
    public void testJuValuesAtZeroRate() {
        QL.info("Testing Ju approximation for American options at zero risk-free rate...");

        final Date today = new Date(19, Month.August, 2026);
        new Settings().setEvaluationDate(today);
        final Market market = new Market(today, new Actual360());
        final PricingEngine engine = new JuQuadraticApproximationEngine(market.process);
        final Exercise exercise = new AmericanExercise(today, today.add(new Period(1, TimeUnit.Years)));

        for (final Option.Type type : new Option.Type[] { Option.Type.Call, Option.Type.Put }) {
            for (final double q : new double[] { 0.04, 0.0 }) {
                for (final double s : new double[] { 70.0, 85.0, 100.0, 115.0, 130.0 }) {
                    final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(type, 100.0), exercise);
                    option.setPricingEngine(engine);
                    market.set(s, q, 0.0, 0.30);
                    final double calculated = option.NPV();
                    market.rRate.setValue(1.0e-10);
                    assertEquals(type + ", spot " + s + ", q " + q, option.NPV(), calculated, 1.0e-6);
                }
            }
        }
    }

    /**
     * C++ americanoption.cpp:498-566: without time value the American price is the European one, or the exercise value
     * if that is larger.
     */
    @Test
    public void testBaroneAdesiWhaleyAndJuAtLowVolatility() {
        QL.info("Testing Barone-Adesi-Whaley and Ju approximations at very low volatility...");

        final Date today = new Date(15, Month.May, 2026);
        new Settings().setEvaluationDate(today);
        final Market market = new Market(today, new Actual365Fixed());
        final Date exDate = today.add(180);
        final double tolerance = 1.0e-6;
        final double band = 1.0e-2;

        for (final Option.Type type : new Option.Type[] { Option.Type.Put, Option.Type.Call }) {
            for (final double s : new double[] { 80.0, 100.0, 120.0 }) {
                for (final double v : new double[] { 1.0e-3, 5.0e-4, 0.0 }) {
                    market.set(s, 0.02, 0.05, v);
                    final PlainVanillaPayoff payoff = new PlainVanillaPayoff(type, 100.0);
                    final VanillaOption european = new VanillaOption(payoff, new EuropeanExercise(exDate));
                    european.setPricingEngine(new AnalyticEuropeanEngine(market.process));
                    final double floor = Math.max(european.NPV(), payoff.get(s));

                    for (final PricingEngine engine : new PricingEngine[] {
                            new BaroneAdesiWhaleyApproximationEngine(market.process),
                            new JuQuadraticApproximationEngine(market.process) }) {
                        final VanillaOption option = new VanillaOption(payoff, new AmericanExercise(today, exDate));
                        option.setPricingEngine(engine);
                        final double calculated = option.NPV();
                        assertTrue(engine.getClass().getSimpleName() + ", " + type + ", spot " + s + ", volatility "
                                + v + ": " + calculated + ", at least " + floor,
                                calculated >= floor - tolerance && calculated <= floor + band);
                    }
                }
            }
        }
    }

    /** An option that is deep in the money, for ten years at most. */
    private record DeepInTheMoney(Option.Type type, double strike, double r, double q, double v, int years) {
    }

    private static void checkNotBelowExerciseValue(final DeepInTheMoney[] cases,
            final List<Function<GeneralizedBlackScholesProcess, PricingEngine>> engines) {
        final Date today = new Date(15, Month.August, 2026);
        new Settings().setEvaluationDate(today);
        for (final DeepInTheMoney c : cases) {
            final BlackScholesMertonProcess process = process(today, 100.0, c.q, c.r, c.v, new Actual365Fixed());
            final PlainVanillaPayoff payoff = new PlainVanillaPayoff(c.type, c.strike);
            for (final Function<GeneralizedBlackScholesProcess, PricingEngine> engine : engines) {
                final VanillaOption option = new VanillaOption(payoff,
                        new AmericanExercise(today, today.add(new Period(c.years, TimeUnit.Years))));
                option.setPricingEngine(engine.apply(process));
                final double intrinsic = payoff.get(100.0);
                final double calculated = option.NPV();
                assertTrue(c + ": " + calculated + ", exercise value " + intrinsic, calculated >= intrinsic);
            }
        }
    }

    /** C++ americanoption.cpp:568-619: deep in the money the correction can be larger than the time value. */
    @Test
    public void testJuNotBelowExerciseValue() {
        QL.info("Testing that the Ju approximation is never worth less than immediate exercise...");
        checkNotBelowExerciseValue(new DeepInTheMoney[] {
                new DeepInTheMoney(Option.Type.Call, 60.0, 0.03, 0.02, 0.10, 3),
                new DeepInTheMoney(Option.Type.Call, 60.0, 0.06, 0.04, 0.10, 10),
                new DeepInTheMoney(Option.Type.Put, 140.0, 0.03, 0.04, 0.03, 10) },
                List.of(JuQuadraticApproximationEngine::new));
    }

    /**
     * C++ americanoption.cpp:621-694: a call with q = 0 and -v^2/2 <= r < 0, and by symmetry a put with r = 0 and
     * -v^2/2 <= q < 0, has a beta of 1 and an infinite perpetual boundary. The results are those for a slightly
     * different carry.
     */
    @Test
    public void testBjerksundStenslandAtUnitBeta() {
        QL.info("Testing Bjerksund-Stensland where beta is one...");

        final Date today = new Date(15, Month.August, 2026);
        new Settings().setEvaluationDate(today);
        final Exercise exercise = new AmericanExercise(today, today.add(new Period(5, TimeUnit.Years)));

        // type, r, q, r moved, q moved
        final Object[][] cases = {
                { Option.Type.Call, -0.005, 0.0, -0.005, 1.0e-6 },
                { Option.Type.Put, 0.0, -0.005, 1.0e-6, -0.005 } };
        for (final Object[] c : cases) {
            final PlainVanillaPayoff payoff = new PlainVanillaPayoff((Option.Type) c[0], 100.0);
            final VanillaOption option = new VanillaOption(payoff, exercise);
            option.setPricingEngine(new BjerksundStenslandApproximationEngine(
                    process(today, 100.0, (Double) c[2], (Double) c[1], 0.20, new Actual365Fixed())));
            final VanillaOption moved = new VanillaOption(payoff, exercise);
            moved.setPricingEngine(new BjerksundStenslandApproximationEngine(
                    process(today, 100.0, (Double) c[4], (Double) c[3], 0.20, new Actual365Fixed())));

            final Map<String, ToDoubleFunction<VanillaOption>> results = Map.of("value", VanillaOption::NPV,
                    "delta", VanillaOption::delta, "gamma", VanillaOption::gamma, "rho", VanillaOption::rho,
                    "dividend rho", VanillaOption::dividendRho, "vega", VanillaOption::vega);
            results.forEach((name, result) -> {
                final double expected = result.applyAsDouble(moved);
                assertEquals(c[0] + ", " + name, expected, result.applyAsDouble(option),
                        1.0e-3 * Math.max(1.0, Math.abs(expected)));
            });
        }

        // where r is exactly -v^2/2, rounding can take the radicand of beta below zero
        final VanillaOption kink = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 100.0), exercise);
        kink.setPricingEngine(new BjerksundStenslandApproximationEngine(
                process(today, 100.0, 0.0, -0.02, 0.20, new Actual360())));
        assertTrue(Double.isFinite(kink.NPV()));
    }

    @Test
    public void testFdValues() {
        QL.info("Testing finite-difference and QR+ engine for American options...");

        final Date today = today();
        final Market market = new Market(today, new Actual360());
        final PricingEngine pdeEngine =
                new FdBlackScholesVanillaEngine(market.process, 100, 400, 0, FdmSchemeDesc.Douglas());
        // C++ calls it the QR+ engine, but it is the same engine on its default grid
        final PricingEngine defaultGrid = new FdBlackScholesVanillaEngine(market.process);
        for (final OptionData data : JU_VALUES) {
            market.set(data.s, data.q, data.r, data.v);
            final VanillaOption option = option(data, today);
            option.setPricingEngine(pdeEngine);
            final double value = option.NPV();
            assertEquals("value, " + data, data.result, value, 8.0e-2);
            option.setPricingEngine(defaultGrid);
            assertEquals("value on the default grid, " + data, value, option.NPV(), 2e-2);
        }
    }

    @Test
    public void testFdAmericanGreeks() {
        QL.info("Testing finite-differences American option greeks...");
        checkFdGreeks(p -> new FdBlackScholesVanillaEngine(p, 50, 100, 0, FdmSchemeDesc.Douglas()));
    }

    @Test
    public void testFdShoutGreeks() {
        QL.info("Testing finite-differences shout option greeks...");
        checkFdGreeks(p -> new FdBlackScholesShoutEngine(p, 50, 100, 0, FdmSchemeDesc.Douglas()));
    }

    /** The two engines on the former finite differences, which C++ no longer has. */
    @Test
    public void testFormerFdEnginesGreeks() {
        checkFdGreeks(FDAmericanEngine::new);
        checkFdGreeks(FDShoutEngine::new);
    }

    private static void checkFdGreeks(final Function<GeneralizedBlackScholesProcess, PricingEngine> engine) {
        final Date today = today();
        final Market market = new Market(today, new Actual360());
        final double u = 100.0;
        for (final Option.Type type : new Option.Type[] { Option.Type.Call, Option.Type.Put }) {
            for (final double strike : new double[] { 50.0, 99.5, 100.0, 100.5, 150.0 }) {
                for (final int year : new int[] { 1, 2 }) {
                    final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(type, strike),
                            new AmericanExercise(today, today.add(new Period(year, TimeUnit.Years))));
                    option.setPricingEngine(engine.apply(market.process));
                    for (final double q : new double[] { 0.04, 0.05, 0.06 }) {
                        for (final double r : new double[] { 0.01, 0.05, 0.15 }) {
                            for (final double v : new double[] { 0.11, 0.50, 1.20 }) {
                                market.set(u, q, r, v);
                                final double value = option.NPV();
                                final double delta = option.delta();
                                final double gamma = option.gamma();
                                if (value <= u * 1.0e-5) {
                                    continue;
                                }
                                final double du = u * 1.0e-4;
                                market.spot.setValue(u + du);
                                final double valueUp = option.NPV();
                                final double deltaUp = option.delta();
                                market.spot.setValue(u - du);
                                final double valueDown = option.NPV();
                                final double deltaDown = option.delta();

                                final String what = type + " at " + strike + ", " + year + "Y, q " + q + ", r " + r
                                        + ", volatility " + v;
                                final double expectedDelta = (valueUp - valueDown) / (2 * du);
                                assertEquals("delta, " + what + ", expected " + expectedDelta + ", was " + delta, 0.0,
                                        Utilities.relativeError(expectedDelta, delta, u), 7.0e-4);
                                final double expectedGamma = (deltaUp - deltaDown) / (2 * du);
                                assertEquals("gamma, " + what + ", expected " + expectedGamma + ", was " + gamma, 0.0,
                                        Utilities.relativeError(expectedGamma, gamma, u), 2.0e-4);
                            }
                        }
                    }
                }
            }
        }
    }

    /** R.L. McDonald and M.D. Schroder, "A parity result for American options". */
    @Test
    public void testCallPutParity() {
        QL.info("Testing call/put parity for American options...");

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(8, Month.April, 2022);
        new Settings().setEvaluationDate(today);

        // spot, strike, days, volatility, r, q
        final double[][] specs = {
            { 100.0, 100.0, 365, 0.5, 0.15, 0.02 },
            { 100.0, 90.0, 365, 0.5, 0.15, 0.02 },
            { 100.0, 125.0, 730, 0.4, 0.15, 0.05 },
            { 100.0, 125.0, 730, 0.4, 0.06, 0.05 }
        };
        final int xGrid = 400;
        final int timeStepsPerYear = 50;

        for (final double[] c : specs) {
            final Date maturityDate = today.add((int) c[2]);
            final int tGrid = (int) (dc.yearFraction(today, maturityDate) * timeStepsPerYear);
            final Exercise exercise = new AmericanExercise(today, maturityDate);

            final Market putMarket = new Market(today, dc);
            putMarket.set(c[0], c[5], c[4], c[3]);
            final VanillaOption put = new VanillaOption(new PlainVanillaPayoff(Option.Type.Put, c[1]), exercise);
            put.setPricingEngine(
                    new FdBlackScholesVanillaEngine(putMarket.process, tGrid, xGrid, 0, FdmSchemeDesc.Douglas()));

            // spot and strike change places, and so do the two rates
            final Market callMarket = new Market(today, dc);
            callMarket.set(c[1], c[4], c[5], c[3]);
            final VanillaOption call = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, c[0]), exercise);
            call.setPricingEngine(
                    new FdBlackScholesVanillaEngine(callMarket.process, tGrid, xGrid, 0, FdmSchemeDesc.Douglas()));

            assertEquals("call/put parity, strike " + c[1] + ", r " + c[4], put.NPV(), call.NPV(), 0.001);
        }
    }

    /**
     * Faithful port of {@code test-suite/americanoption.cpp:2174}
     * {@code BOOST_AUTO_TEST_CASE(testFdEarliestExerciseDate)}.
     *
     * <p>Verifies that the FD engine honours the earliest-exercise date on an {@code AmericanExercise}:
     * a deep ITM American put with a restricted exercise window must be cheaper than full American but
     * still richer than the European benchmark, and price must rise monotonically with window width.
     */
    @Test
    public void testFdEarliestExerciseDate() {
        QL.info("Testing that the FD engine respects the earliest date for American exercise...");

        final Date today = new Date(15, Month.January, 2025);
        new Settings().setEvaluationDate(today);
        final DayCounter dc = new Actual365Fixed();

        final double S0 = 80.0;
        final double K = 100.0;
        final double sigma = 0.25;
        final double r = 0.05;
        final double q = 0.0;

        final SimpleQuote spotQuote = new SimpleQuote(S0);
        final SimpleQuote qQuote = new SimpleQuote(q);
        final SimpleQuote rQuote = new SimpleQuote(r);
        final SimpleQuote volQuote = new SimpleQuote(sigma);
        final Handle<Quote> spot = new Handle<Quote>(spotQuote);
        final YieldTermStructure qTS = Utilities.flatRate(today, qQuote, dc);
        final YieldTermStructure rTS = Utilities.flatRate(today, rQuote, dc);
        final BlackVolTermStructure volTS = Utilities.flatVol(today, volQuote, dc);

        final BlackScholesMertonProcess bsmProcess = new BlackScholesMertonProcess(
                spot,
                new Handle<YieldTermStructure>(qTS),
                new Handle<YieldTermStructure>(rTS),
                new Handle<BlackVolTermStructure>(volTS));

        final Date maturity = today.add(new Period(1, TimeUnit.Years));
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, K);

        // Full American exercise
        final Exercise fullExercise = new AmericanExercise(today, maturity);
        final VanillaOption fullOption = new VanillaOption(payoff, fullExercise);
        final PricingEngine fdEngine = new FdBlackScholesVanillaEngine(
                bsmProcess, 200, 200, 0, FdmSchemeDesc.Douglas());
        fullOption.setPricingEngine(fdEngine);
        final double fullPrice = fullOption.NPV();

        // European benchmark
        final Exercise euroExercise = new EuropeanExercise(maturity);
        final VanillaOption euroOption = new VanillaOption(payoff, euroExercise);
        final PricingEngine euroEngine = new AnalyticEuropeanEngine(bsmProcess);
        euroOption.setPricingEngine(euroEngine);
        final double euroPrice = euroOption.NPV();

        final double earlyExPremium = fullPrice - euroPrice;

        // Sanity: the early exercise premium should be significant for this deep ITM put with 5% rates
        assertTrue("early-exercise premium should be > 1.0, got " + earlyExPremium, earlyExPremium > 1.0);

        // Restricted exercise: only last 3 months
        final Date lateStart = maturity.sub(new Period(3, TimeUnit.Months));
        final Exercise lateExercise = new AmericanExercise(lateStart, maturity);
        final VanillaOption lateOption = new VanillaOption(payoff, lateExercise);
        lateOption.setPricingEngine(fdEngine);
        final double latePrice = lateOption.NPV();

        // The restricted option should be worth less than full American
        assertTrue("Restricting exercise window should reduce price: full=" + fullPrice + " late=" + latePrice,
                fullPrice - latePrice > 0.01);

        // The restricted option should be worth more than European (some early-exercise value remains)
        assertTrue("Restricted American should exceed European: late=" + latePrice + " euro=" + euroPrice,
                latePrice > euroPrice + 0.01);

        // Monotonicity: longer exercise window -> higher price
        final Date midStart = maturity.sub(new Period(6, TimeUnit.Months));
        final Exercise midExercise = new AmericanExercise(midStart, maturity);
        final VanillaOption midOption = new VanillaOption(payoff, midExercise);
        midOption.setPricingEngine(fdEngine);
        final double midPrice = midOption.NPV();

        assertTrue("Wider window should give higher price: 6M=" + midPrice + " 3M=" + latePrice,
                midPrice >= latePrice - 1e-8);
        assertTrue("Full window should give highest price: full=" + fullPrice + " 6M=" + midPrice,
                fullPrice >= midPrice - 1e-8);
    }

    /** Faithful port of {@code test-suite/americanoption.cpp:562} {@code BOOST_AUTO_TEST_CASE(testFDShoutNPV)}. */
    @Test
    public void testFDShoutNPV() {
        QL.info("Testing finite-differences shout option pricing...");

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(4, Month.February, 2021);
        new Settings().setEvaluationDate(today);

        final SimpleQuote spotQuote = new SimpleQuote(100.0);
        final Handle<Quote> spot = new Handle<Quote>(spotQuote);
        final YieldTermStructure qTS = Utilities.flatRate(today, new SimpleQuote(0.03), dc);
        final YieldTermStructure rTS = Utilities.flatRate(today, new SimpleQuote(0.06), dc);
        final BlackVolTermStructure volTS = Utilities.flatVol(today, new SimpleQuote(0.25), dc);

        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                spot,
                new Handle<YieldTermStructure>(qTS),
                new Handle<YieldTermStructure>(rTS),
                new Handle<BlackVolTermStructure>(volTS));

        final Date maturityDate = today.add(new Period(5, TimeUnit.Years));

        // strike, type, expected
        final double[][] descs = {
                { 105.0, 0.0, 19.136 }, // Put
                { 105.0, 1.0, 28.211 }, // Call
                { 120.0, 0.0, 28.02 },  // Put
                {  80.0, 1.0, 40.785 }, // Call
        };

        final FdBlackScholesShoutEngine engine = new FdBlackScholesShoutEngine(
                process, 400, 200, 0, FdmSchemeDesc.Douglas());

        for (final double[] desc : descs) {
            final double strike = desc[0];
            final Option.Type type = (desc[1] == 1.0) ? Option.Type.Call : Option.Type.Put;
            final double expected = desc[2];

            final VanillaOption option = new VanillaOption(
                    new PlainVanillaPayoff(type, strike),
                    new AmericanExercise(maturityDate));
            option.setPricingEngine(engine);

            final double calculated = option.NPV();
            final double tol = 2.0e-2;
            final double diff = Math.abs(calculated - expected);
            if (diff > tol) {
                fail("failed to reproduce known shout option price for "
                        + "\n    strike:     " + strike
                        + "\n    option type:" + ((type == Option.Type.Call) ? "Call" : "Put")
                        + "\n    calculated: " + calculated
                        + "\n    expected:   " + expected
                        + "\n    difference: " + diff
                        + "\n    tolerance:  " + tol);
            }
        }
    }

    /** Faithful port of {@code test-suite/americanoption.cpp:619} {@code BOOST_AUTO_TEST_CASE(testZeroVolFDShoutNPV)}. */
    @Test
    public void testZeroVolFDShoutNPV() {
        QL.info("Testing zero volatility shout option pricing with discrete dividends...");

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(14, Month.February, 2021);
        new Settings().setEvaluationDate(today);

        final SimpleQuote spotQuote = new SimpleQuote(100.0);
        final Handle<Quote> spot = new Handle<Quote>(spotQuote);
        final YieldTermStructure qTS = Utilities.flatRate(today, new SimpleQuote(0.03), dc);
        final YieldTermStructure rTS = Utilities.flatRate(today, new SimpleQuote(0.07), dc);
        final BlackVolTermStructure volTS = Utilities.flatVol(today, new SimpleQuote(1.0e-6), dc);

        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                spot,
                new Handle<YieldTermStructure>(qTS),
                new Handle<YieldTermStructure>(rTS),
                new Handle<BlackVolTermStructure>(volTS));

        final Date maturityDate = today.add(new Period(1, TimeUnit.Years));
        final Date dividendDate = today.add(new Period(3, TimeUnit.Months));
        final double dividendAmount = 10.0;

        final DividendSchedule dividends = new DividendSchedule();
        dividends.add(new FixedDividend(dividendAmount, dividendDate));

        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(Option.Type.Put, 100.0),
                new AmericanExercise(today, maturityDate));
        option.setPricingEngine(new FdBlackScholesVanillaEngine(
                process, dividends, 50, 50, 0, FdmSchemeDesc.Douglas()));
        final double americanNPV = option.NPV();

        final VanillaOption option2 = new VanillaOption(
                new PlainVanillaPayoff(Option.Type.Put, 100.0),
                new AmericanExercise(today, maturityDate));
        option2.setPricingEngine(new FdBlackScholesShoutEngine(
                process, dividends, 50, 50, 0, FdmSchemeDesc.Douglas()));
        final double shoutNPV = option2.NPV();

        final double df = rTS.discount(maturityDate) / rTS.discount(dividendDate);
        final double tol = 1.0e-3;
        final double diff = Math.abs(americanNPV - shoutNPV / df);

        if (diff > tol) {
            fail("failed to reproduce American option NPV with shout option pricing engine for "
                    + "\n    calculated: " + (shoutNPV / df)
                    + "\n    expected  : " + americanNPV
                    + "\n    difference: " + diff
                    + "\n    tolerance:  " + tol);
        }
    }

    /** Faithful port of {@code test-suite/americanoption.cpp:675} {@code BOOST_AUTO_TEST_CASE(testLargeDividendShoutNPV)}. */
    @Test
    public void testLargeDividendShoutNPV() {
        QL.info("Testing zero strike shout option pricing with discrete dividends...");

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(21, Month.February, 2021);
        new Settings().setEvaluationDate(today);

        final double s0 = 100.0;
        final double vol = 0.25;

        final SimpleQuote spotQuote = new SimpleQuote(s0);
        final Handle<Quote> spot = new Handle<Quote>(spotQuote);
        final YieldTermStructure qTS = Utilities.flatRate(today, new SimpleQuote(0.00), dc);
        final YieldTermStructure rTS = Utilities.flatRate(today, new SimpleQuote(0.00), dc);
        final BlackVolTermStructure vTS = Utilities.flatVol(today, new SimpleQuote(vol), dc);

        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                spot,
                new Handle<YieldTermStructure>(qTS),
                new Handle<YieldTermStructure>(rTS),
                new Handle<BlackVolTermStructure>(vTS));

        final Date maturityDate = today.add(new Period(6, TimeUnit.Months));
        final Date dividendDate = today.add(new Period(3, TimeUnit.Months));
        final double divAmount = 30.0;

        final DividendSchedule dividends = new DividendSchedule();
        dividends.add(new FixedDividend(divAmount, dividendDate));

        final double strike = 80.0;
        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(Option.Type.Call, strike),
                new AmericanExercise(today, maturityDate));
        option.setPricingEngine(new FdBlackScholesShoutEngine(
                process, dividends, 100, 400, 0, FdmSchemeDesc.Douglas()));
        final double calculated = option.NPV();

        final VanillaOption refOption = new VanillaOption(
                new PlainVanillaPayoff(Option.Type.Call, strike),
                new AmericanExercise(today, dividendDate));
        refOption.setPricingEngine(new FdBlackScholesShoutEngine(
                process, 100, 400, 0, FdmSchemeDesc.Douglas()));
        final double expected = refOption.NPV()
                * rTS.discount(maturityDate) / rTS.discount(dividendDate);

        final double tol = 5.0e-2; // matches v1.42.1 — large-dividend FD cross-check tolerance
        final double diff = Math.abs(expected - calculated);

        if (diff > tol) {
            fail("failed to reproduce American option NPV with shout option pricing engine for "
                    + "\n    calculated: " + calculated
                    + "\n    expected  : " + expected
                    + "\n    difference: " + diff
                    + "\n    tolerance:  " + tol);
        }
    }

    /**
     * Faithful port of {@code test-suite/americanoption.cpp:2630}
     * {@code BOOST_AUTO_TEST_CASE(testBaroneAdesiWhaleyNegativeRates)}.
     *
     * <p>With a negative rate a put is not exercised early if the dividend yield is not below the rate: it has the
     * European value. A call can be exercised early, and then its critical price is refused.
     */
    @Test
    public void testBaroneAdesiWhaleyNegativeRates() {
        QL.info("Testing Barone-Adesi-Whaley engine with negative rates...");

        final Date today = new Settings().evaluationDate().clone();
        final DayCounter dc = new Actual360();

        final SimpleQuote spot = new SimpleQuote(36.0);
        final SimpleQuote qRate = new SimpleQuote(0.0);
        final SimpleQuote rRate = new SimpleQuote(-0.012);
        final SimpleQuote vol = new SimpleQuote(0.20);

        final BlackScholesMertonProcess stochProcess = new BlackScholesMertonProcess(
                new Handle<Quote>(spot),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, qRate, dc)),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, rRate, dc)),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, vol, dc)));

        final StrikedTypePayoff putPayoff = new PlainVanillaPayoff(Option.Type.Put, 40.0);
        final Date exDate = today.add(new Period(1, TimeUnit.Years));
        final Exercise exercise = new AmericanExercise(today, exDate);

        final VanillaOption putOption = new VanillaOption(putPayoff, exercise);
        putOption.setPricingEngine(new BaroneAdesiWhaleyApproximationEngine(stochProcess));

        final VanillaOption europeanPut = new VanillaOption(putPayoff, new EuropeanExercise(exDate));
        europeanPut.setPricingEngine(new AnalyticEuropeanEngine(stochProcess));
        assertTight(europeanPut.NPV(), putOption.NPV(), 1.0e-6);

        putOption.setPricingEngine(new JuQuadraticApproximationEngine(stochProcess));
        assertTight(europeanPut.NPV(), putOption.NPV(), 1.0e-6);

        // also verify with a call and positive dividends
        final StrikedTypePayoff callPayoff = new PlainVanillaPayoff(Option.Type.Call, 40.0);
        qRate.setValue(0.06);
        final VanillaOption callOption = new VanillaOption(callPayoff, exercise);
        callOption.setPricingEngine(new BaroneAdesiWhaleyApproximationEngine(stochProcess));
        assertNegativeRateRefused(callOption);

        // with r < q <= 0 early exercise can be optimal, so this is not a European option
        spot.setValue(100.0);
        qRate.setValue(0.0);
        rRate.setValue(-0.05);
        vol.setValue(0.03);
        final VanillaOption itmCall = new VanillaOption(new PlainVanillaPayoff(Option.Type.Call, 80.0),
                new AmericanExercise(today, today.add(new Period(3, TimeUnit.Years))));
        itmCall.setPricingEngine(new BaroneAdesiWhaleyApproximationEngine(stochProcess));
        assertNegativeRateRefused(itmCall);
        itmCall.setPricingEngine(new JuQuadraticApproximationEngine(stochProcess));
        assertNegativeRateRefused(itmCall);
    }

    private static void assertNegativeRateRefused(final VanillaOption option) {
        final String message = assertThrows(LibraryException.class, option::NPV).getMessage();
        assertTrue(message, message.contains("negative interest rates"));
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testQdPlusBoundaryValues}
     * (test-suite/americanoption.cpp). Verifies the QD+ exercise-boundary approximation matches the cached reference
     * values to 1e-12 at five fixed sub-times.
     */
    @Test
    public void testQdPlusBoundaryValues() {
        QL.info("Testing QD+ boundary approximation...");

        final double S = 100.0;
        final double K = 120.0;
        final double r = 0.1;
        final double q = 0.03;
        final double sigma = 0.25;
        final double maturity = 5.0;

        final QdPlusAmericanEngine qrPlusEngine = new QdPlusAmericanEngine(null, 10);

        // tau -> expected boundary
        final double[][] testCaseSpecs = {
                { 4.9, 87.76960949965387 },
                { 4.0, 88.39053003614612 },
                { 2.5, 90.14327315762256 },
                { 1.0, 94.49793803095984 },
                { 0.1, 106.2588964442338 }
        };

        for (final double[] spec : testCaseSpecs) {
            final double tau = spec[0];
            final double expected = spec[1];

            final double[] calc = qrPlusEngine.putExerciseBoundaryAtTau(S, K, r, q, sigma, maturity, tau);
            final double boundary = calc[1];
            final int nrEvaluations = (int) calc[0];

            final double diff = Math.abs(boundary - expected);
            final double tol = 1e-12;

            if (diff > tol) {
                fail("failed to reproduce QR+ boundary approximation"
                        + "\n    calculated: " + boundary
                        + "\n    expected:   " + expected
                        + "\n    difference: " + diff
                        + "\n    tolerance:  " + tol);
            }
            if (nrEvaluations > 10) {
                fail("failed to reproduce rate of convergence: " + nrEvaluations + " > 10");
            }
        }
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testQdPlusBoundaryConvergence}
     * (test-suite/americanoption.cpp). Sweeps r/q/K and the five solver flavours, checking evaluation-count caps.
     */
    @Test
    public void testQdPlusBoundaryConvergence() {
        QL.info("Testing QD+ boundary convergence...");

        final double S = 100.0;
        final double sigma = 0.25;
        final double maturity = 10.0;

        // {r, q, strike, maxEvaluations}
        final double[][] testCases = {
                { 0.10, 0.03, 120, 2000 },
                { 0.0001, 0.03, 120, 2000 },
                { 0.0001, 0.000002, 120, 2000 },
                { 0.01, 0.75, 120, 2000 },
                { 0.03, 0.0, 30, 2000 },
                { 0.03, 0.0, 1e7, 2500 },
                { 0.075, 0.0, 1e-8, 2000 }
        };

        final QdPlusAmericanEngine.SolverType[] solvers = {
                QdPlusAmericanEngine.SolverType.Brent,
                QdPlusAmericanEngine.SolverType.Newton,
                QdPlusAmericanEngine.SolverType.Ridder,
                QdPlusAmericanEngine.SolverType.Halley,
                QdPlusAmericanEngine.SolverType.SuperHalley
        };

        for (final double[] testCase : testCases) {
            for (final QdPlusAmericanEngine.SolverType solverType : solvers) {
                final QdPlusAmericanEngine eng = new QdPlusAmericanEngine(null, -1, solverType, 1e-8);
                int nrEvaluations = 0;
                for (double t = 0.0; t < maturity; t += 0.1) {
                    final double[] calc = eng.putExerciseBoundaryAtTau(
                            S, testCase[2], testCase[0], testCase[1], sigma, maturity, t);
                    nrEvaluations += (int) calc[0];
                }
                final int maxEvaluations =
                        (solverType == QdPlusAmericanEngine.SolverType.Halley
                                || solverType == QdPlusAmericanEngine.SolverType.SuperHalley)
                        ? 750 : (int) testCase[3];
                if (nrEvaluations > maxEvaluations) {
                    fail("QR+ boundary approximation failed to converge"
                            + "\n    evaluations: " + nrEvaluations
                            + "\n    max eval:    " + maxEvaluations
                            + "\n    Solver:      " + solverType
                            + "\n    r:           " + testCase[0]
                            + "\n    q:           " + testCase[1]
                            + "\n    K:           " + testCase[2]);
                }
            }
        }
    }

    @Test
    public void testQdAmericanEngines() {
        QL.info("Testing QD+ American option pricing...");

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(1, Month.June, 2022);
        new Settings().setEvaluationDate(today);

        // type (1 call, -1 put), spot, strike, days, volatility, r, q, expected value, precision
        final double[][] edgeTestCases = {
                // standard put option
                { -1, 100.0, 120.0, 3650, 0.25, 0.10, 0.03, 22.97383256003585, 1e-8 },
                // call-put parity on standard option
                { 1, 120.0, 100.0, 3650, 0.25, 0.03, 0.10, 22.97383256003585, 1e-8 },
                // zero strike put
                { -1, 100.0, 0.0, 365, 0.25, 0.02, 0.02, 0.0, 1e-14 },
                { -1, 100.0, 1e-8, 365, 0.25, 0.02, 0.02, 0.0, 1e-14 },
                // zero strike call
                { 1, 100.0, 0.0, 365, 0.25, 0.05, 0.01, 100.0, 1e-11 },
                { 1, 100.0, 1e-7, 365, 0.25, 0.05, 0.01, 100.0-1e-7, 1e-9 },
                // zero vol call
                { 1, 100.0, 50.0, 365, 0.0, 0.05, 0.01, 51.4435121498811085, 1e-10 },
                { 1, 100.0, 50.0, 365, 1e-8, 0.05, 0.01, 51.4435121498811156, 1e-8 },
                // zero vol put 1
                { -1, 100.0, 120.0, 4*3650, 1e-6, 0.01, 0.50, 108.980920365700442, 1e-4 },
                { -1, 100.0, 120.0, 4*3650, 0.0, 0.01, 0.50, 108.980904561184602, 1e-10 },
                // zero vol put 2
                { -1, 100.0, 120.0, 365, 1e-7, 0.05, 0.01, 20.0, 1e-9 },
                { -1, 100.0, 120.0, 365, 0.0, 0.05, 0.01, 20.0, 1e-12 },
                // zero vol put 3
                { -1, 100.0, 120.0, 365, 1e-7, 0.00, 0.05, 24.8770575499286082, 1e-8 },
                { -1, 100.0, 120.0, 365, 0.0, 0.00, 0.05, 24.8770575499286082, 1e-10 },
                // zero spot put
                { -1, 1e-6, 120.0, 365, 0.25, -0.075, 0.05, 129.346097154926355, 1e-9 },
                { -1, 0.0, 120.0, 365, 0.25, -0.075, 0.05, 129.346098106155779, 1e-10 },
                // zero spot call
                { 1, 1e-6, 120.0, 365, 0.25, 0.075, 0.05, 0.0, 1e-14 },
                { 1, 0.0, 120.0, 365, 0.25, 0.075, 0.05, 0.0, 1e-14 },
                // put option with one day left
                { -1, 100.0, 120.0, 1, 0.25, 0.05, 0.0, 20.0, 1e-10 },
                // put option at maturity
                { -1, 100.0, 120.0, 0, 0.25, 0.05, 0.0, 0.0, 1e-14 },
                // zero everything
                { -1, 0.0, 0.0, 365, 0.0, 0.0, 0.0, 0.0, 1e-14 },
                // zero strike call with zero vol
                { 1, 100.0, 1e-7, 365, 1e-8, 0.05, 0.025, 100.0-1e-7, 1e-8 },
                { 1, 100.0, 0.0, 365, 1e-8, 0.05, 0.025, 100.0, 1e-8 },
                { 1, 100.0, 1e-7, 365, 0.0, 0.05, 0.025, 100.0-1e-7, 1e-8 },
                { 1, 100.0, 0.0, 365, 0.0, 0.05, 0.025, 100.0, 1e-8 },
                // zero spot call with zero vol
                { 1, 1e-8, 100, 365, 1e-8, 0.05, 0.025, 0.0, 1e-10 },
                { 1, 0.0, 100, 365, 0.0, 0.05, 0.025, 0.0, 1e-14 },
                // zero interest rate call
                { 1, 100, 100, 365, 0.25, 0.0, 0.025, 8.871505915120776, 1e-8 },
                // zero dividend rate call
                { 1, 100, 100, 365, 0.25, 0.05, 0.0, 12.3359989303687243, 1e-8 },
                // extreme spot call
                { 1, 1e10, 100, 365, 0.25, 0.01, 0.05, 1e10-100.0, -1 },
                // extreme strike call
                { 1, 100, 1e10, 365, 0.25, 0.01, 0.05, 0.0, 1e-14 },
                // extreme vol call
                { 1, 100, 100, 365, 100.0, 0.01, 0.05, 99.9874942266127, 1e-8 },
                // extreme dividend yield call
                { 1, 100, 100, 365, 0.25, 0.10, 10.0, 0.1159627202107989, 1e-8 },
                // extreme maturity call
                { 1, 100, 100, 170*365, 0.25, 0.01, 0.002, 80.37468392429741, 1e-8 }
        };

        final double[] pdeValues = {
                581.46895, 113.78442, 581.44547, 1408.579, 49.19448, 1060.27367, 834.83366, 176.48305, 120.38008,
                307.11264, 602.7006, 233.80171, 204.74596, 0.30987, 0, 0, 5.36215, 0.01711, 0, 84.51193, 0.67131,
                0.06414, 152.67188, 54.75257, 90.31861, 168.50289, 18.38926, 0, 282.4995, 0, 0.08428, 12.30929,
                42.26359, 139.87748, 0.28724, 0.00421, 0, 0.00206, 0, 658.60427, 140.51139, 23.17387, 0.35612, 0,
                909.14828, 0, 0.11549, 5.46749, 144.25428, 2576.6754, 562.16484, 0, 122.725, 383.48463, 278.7447,
                3.52566, 82.34348, 81.06139, 0, 10.42824, 4.95917, 25.28602, 31.38869, 3.53697, 0, 0.012, 0, 0.4263,
                162.16184, 0.4618, 97.714, 283.03442, 0.38176, 70.25367, 134.94142, 2.19293, 226.4746, 76.74309,
                46.03123, 15.76214, 0.01666, 1806.26208, 0, 103.93726, 6.82956, 337.81301, 0.64236, 677.63248,
                25.01763, 443.79052, 1793.78327, 118.6293, 185.79849, 11.59313, 679.01736, 17.99005, 403.57554,
                1.67418, 0, 0.03795, 3326.09089, 71.1996, 0, 485.10353, 0, 1681.25166, 0, 43.15432, 0.75825, 0.05895,
                34.71493, 0.00015, 5.58671, 115.98793, 37.7713, 399.24494, 0.00766, 445.42207, 152.65397, 0, 47.05874,
                0.96921, 14.21875, 257.84754, 109.62533, 2553.99295, 138.46663, 192.33614, 81.41877, 18.21403,
                113.926, 27.28409, 174.77093, 42.70527, 0.90326, 0, 967.9901, 616.0143, 253.56442, 0.00397,
                2493.82098, 9.29406, 11.00023, 0, 0, 234.12481, 0, 72.46356, 0, 9.00932, 48.67934, 29.42756, 13.4271,
                0, 0, 0, 0, 20.71417, 48.57474, 2.26452, 0, 109.0243, 0, 21.26801, 1.21164, 0, 86.25232, 36.00437,
                4.53844, 7.40503, 313.53602, 379.76105, 165.84347, 77.19665, 9.02466, 0.10634, 214.84982, 6.13387,
                133.44645, 303.25953, 0, 134.26724, 246.89804, 0, 123.32975, 32.83429, 9.56819, 7.42582, 0, 73.82832,
                196.84831, 0.00001, 72.70391, 2173.8649, 123.00513, 153.83539, 21.63003, 209.84752, 30.12425, 0,
                197.6502, 0, 164.02863, 7.65143, 56.57631, 2392.70018, 0, 0, 34.23457, 171.08459, 0.49387, 31.13395,
                237.68801, 0.01262, 0, 0, 0, 0, 41.56635, 0, 8.41535, 55.01775, 310.50094, 0, 14.85456, 174.34018,
                7.19772, 0.00001, 0, 91.70874, 0.00001, 17.51724, 0.00587, 0, 532.24902, 2.05553, 36.80843, 0,
                33.39288, 0.00006, 0.04439, 1.3434, 0, 0.41816, 926.37642, 0, 247.61559, 151.98965, 0.35243, 4.33198,
                23294.47744, 0.00791, 12.51996, 53.47727, 167.95572, 0.0062, 6.8482, 0, 347.83408, 852.85742,
                558.21422, 0, 53.89293, 78.61011, 187.3978, 9.18927, 0.00553, 113.48101, 1467.30556, 74.82251,
                94.84476, 0, 101.3649, 59.27007, 0, 773.81251, 0, 542.7889, 0, 68.96209, 96.0435, 0.00004, 0.10738,
                0.00187, 324.97758, 245.68455, 30.52818, 129.84472, 0, 46.86288, 368.41675, 139.29763, 4.4393,
                16.29594, 25.7554, 64.02621, 89.41363, 0.62751, 219.65237, 0.26039, 0, 12.02172, 101.97733, 69.37456,
                45.81122, 1263.33603, 164.31607, 15.88788, 0, 48.77797, 0.13233, 147.16808, 10.31217, 7.50634,
                7.48611, 177.95409, 225.77562, 3.56947, 0.02531, 4.88869, 8.76632, 0, 0, 0.02214, 305.08468, 44.52185,
                182.17332, 538.31458, 0, 46.97229, 0, 31.94202, 410.43038, 0, 70.35432, 15.58346, 74.14177, 953.67663,
                11.79128, 59.83061, 0, 37.86557, 1184.22731, 2411.37823, 0, 0, 0, 0, 49.3179, 236.38654, 21.36225,
                218.048, 517.57006, 0, 0, 12.52933, 256.71967, 0.00025, 1.47981, 158.19166, 0, 1923.70709, 4.94441,
                1199.81196, 45.92353, 85.73255, 14.91338, 88.81459, 21.42459, 3456.9466, 31.97838, 233.26863,
                49.34801, 2684.07758, 0, 0, 32.24149, 0, 111.79552, 0.00506, 8.77602, 0, 406.54213, 0.32974,
                365.53998, 1.49714, 19.65603, 37.33877, 205.06928, 0.01805, 589.23478, 9.58273, 0.02946, 286.48706,
                463.34512, 528.21392, 0, 47.71294, 21.0864, 114.81771, 80.489, 21.30905, 41.95873, 19.03598,
                156.09295, 0, 73.6509, 0, 0, 168.17576, 0, 32.71243, 36.75044, 177.64583, 0.05618, 156.38616,
                1370.4754, 24.5976, 59.83173, 0, 354.93074, 34.96889, 0.00532, 16.95287, 1259.72993, 241.05777,
                18.9778, 0.57635, 43.98093, 25.2678, 369.39896, 0.31549, 0, 31.95512, 101.60559, 11.22079, 970.16273,
                0, 0, 1.55445, 0, 18.6067, 0, 1124.20117, 52.67762, 10.38273, 0, 10.22588, 251.27813, 0, 431.82244, 0,
                1.31252, 0, 84.72154, 100.98411, 160.95557, 129.51372, 0.00026, 103.81663, 421.64767, 0.00031, 0,
                104.48529, 162.59225, 0, 1504.0869, 88.11253, 4.14052, 0.07195, 203.78754, 0.00002, 42.5395, 0,
                17.05087, 26.89157, 64.64923, 0, 390.87453, 124.55406, 0.01018, 94.23963
        };

        // the options of the values above are random
        final InverseCumulativeRng<MersenneTwisterUniformRng, InverseCumulativeNormal> rng =
                new InverseCumulativeRng<MersenneTwisterUniformRng, InverseCumulativeNormal>(
                        new MersenneTwisterUniformRng(12345L), new InverseCumulativeNormal());
        final List<double[]> testCases = new ArrayList<double[]>();
        for (final double pdeValue : pdeValues) {
            final double type = rng.next().value() > 0 ? 1 : -1;
            final double spot = 100 * Math.exp(1.5 * rng.next().value());
            final double strike = 100 * Math.exp(1.5 * rng.next().value());
            final int days = (int) (1 + 365 * Math.exp(2 * rng.next().value()));
            final double vol = 0.5 * Math.exp(rng.next().value());
            final double r = 0.10 * Math.exp(rng.next().value());
            final double q = 0.10 * Math.exp(rng.next().value());
            testCases.add(new double[] { type, spot, strike, days, vol, r, q, pdeValue, -1 });
        }
        testCases.addAll(Arrays.asList(edgeTestCases));

        final Market market = new Market(today, dc);
        final QdPlusAmericanEngine engine =
                new QdPlusAmericanEngine(market.process, 8, QdPlusAmericanEngine.SolverType.Halley, 1e-10);
        final List<String> failures = new ArrayList<String>();
        for (final double[] c : testCases) {
            market.set(c[1], c[6], c[5], c[4]);
            final VanillaOption option = new VanillaOption(
                    new PlainVanillaPayoff(c[0] > 0 ? Option.Type.Call : Option.Type.Put, c[2]),
                    new AmericanExercise(today, today.add((int) c[3])));
            option.setPricingEngine(engine);

            final double calculated = option.NPV();
            final double expected = c[7];
            final double precision = c[8] > 0 ? c[8] : expected > 0.1 ? 0.005 * expected : 5e-4;
            if (!(Math.abs(expected - calculated) <= precision)) {
                failures.add("expected " + expected + " but was " + calculated + ", " + Arrays.toString(c));
            }
        }
        assertTrue(failures.size() + " of " + testCases.size() + " wrong: " + failures, failures.isEmpty());
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testQdFpIterationScheme}
     * (test-suite/americanoption.cpp lines 1368-1392). Checks the public surface
     * of each {@link org.jquantlib.pricingengines.vanilla.qdfp.QdFpIterationScheme}
     * implementation: node counts and that each scheme's integrator integrates
     * the standard normal density on {@code [-10, 10]} to 1 within {@code tol}.
     */
    @Test
    public void testQdFpIterationScheme() {
        QL.info("Testing Legendre and tanh-sinh iteration scheme for QD+ fixed-point American engine...");

        final double tol = 1e-8;
        final int l = 32, m = 6, n = 18, p = 36;

        final org.jquantlib.pricingengines.vanilla.qdfp.QdFpIterationScheme[] schemes = {
                new QdFpLegendreScheme(l, m, n, p),
                new QdFpLegendreTanhSinhScheme(l, m, n, tol),
                new org.jquantlib.pricingengines.vanilla.qdfp.QdFpTanhSinhIterationScheme(m, n, tol)
        };

        final org.jquantlib.math.distributions.NormalDistribution nd =
                new org.jquantlib.math.distributions.NormalDistribution();

        for (final org.jquantlib.pricingengines.vanilla.qdfp.QdFpIterationScheme scheme : schemes) {
            org.junit.Assert.assertEquals(n, scheme.getNumberOfChebyshevInterpolationNodes());
            org.junit.Assert.assertEquals(1, scheme.getNumberOfJacobiNewtonFixedPointSteps());
            org.junit.Assert.assertEquals(m - 1, scheme.getNumberOfNaiveFixedPointSteps());

            final double fpIntegral = scheme.getFixedPointIntegrator().op(nd, -10.0, 10.0);
            org.junit.Assert.assertEquals("fixed-point integrator should integrate the std-normal pdf to 1",
                    1.0, fpIntegral, tol);

            final double bpIntegral = scheme.getExerciseBoundaryToPriceIntegrator().op(nd, -10.0, 10.0);
            org.junit.Assert.assertEquals("boundary-to-price integrator should integrate the std-normal pdf to 1",
                    1.0, bpIntegral, tol);
        }
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testAndersenLakeHighPrecisionExample}
     * (test-suite/americanoption.cpp). Andersen-Lake-Offengenden Table — high-precision literature reference.
     *
     * <p>Uses the QdFpLegendreTanhSinhScheme(l, m, n, tol) directly; per-test tolerance from the literature table.
     */
    @Test
    public void testAndersenLakeHighPrecisionExample() {
        QL.info("Testing Andersen, Lake and Offengenden high precision example...");

        // {l, m, n, r, expected_FP_A, expected_FP_B, tol}
        final double[][] cases = {
                { 24, 3, 9,  0.05, 0.1069528125898476, 0.1069524359360852, 1e-6 },
                {  5, 1, 4,  0.05, 0.1070237787625299, 0.1070042740171235, 1e-3 },
                { 11, 2, 5,  0.05, 0.106938750864602,  0.1069479057531648, 1e-4 },
                { 35, 8, 16, 0.05, 0.1069527032381714, 0.106952558361499,  1e-9 },
                { 65, 8, 32, 0.05, 0.1069527028247546, 0.1069526779971959, 1e-11 },
                {  5, 1, 4, 0.075, 0.3674420299196104, 0.3674766444325588, 1e-3 },
                { 11, 2, 5, 0.075, 0.3671056766787473, 0.3671024005532715, 1e-4 },
                { 35, 8, 16,0.075, 0.3671116758420414, 0.3671111055677869, 1e-9 },
                { 65, 8, 32,0.075, 0.3671112309062572, 0.3671111267813689, 1e-11 }
        };

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(25, Month.July, 2022);
        new Settings().setEvaluationDate(today);

        final SimpleQuote spot = new SimpleQuote(100.0);
        final double strike = 100.0;
        final double q = 0.05;
        final double vol = 0.25;
        final Date maturityDate = today.clone().addAssign(new Period(1, TimeUnit.Years));
        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, strike);

        for (final double[] tc : cases) {
            final int l = (int) tc[0];
            final int m = (int) tc[1];
            final int n = (int) tc[2];
            final double r = tc[3];
            final double[] expected = { tc[4], tc[5] };
            final double tol = tc[6];

            final BlackScholesMertonProcess bsProcess = new BlackScholesMertonProcess(
                    new Handle<Quote>(spot),
                    new Handle<YieldTermStructure>(Utilities.flatRate(today, q, dc)),
                    new Handle<YieldTermStructure>(Utilities.flatRate(today, r, dc)),
                    new Handle<BlackVolTermStructure>(Utilities.flatVol(today, vol, dc)));

            final VanillaOption americanOption = new VanillaOption(payoff,
                    new AmericanExercise(today, maturityDate));
            final VanillaOption europeanOption = new VanillaOption(payoff,
                    new EuropeanExercise(maturityDate));
            europeanOption.setPricingEngine(new AnalyticEuropeanEngine(bsProcess));
            final double europeanNPV = europeanOption.NPV();

            final QdFpAmericanEngine.FixedPointEquation[] schemes = {
                    QdFpAmericanEngine.FixedPointEquation.FP_A,
                    QdFpAmericanEngine.FixedPointEquation.FP_B
            };
            for (int i = 0; i < 2; ++i) {
                americanOption.setPricingEngine(new QdFpAmericanEngine(bsProcess,
                        new QdFpLegendreTanhSinhScheme(l, m, n, tol), schemes[i]));
                final double americanNPV = americanOption.NPV();
                final double premium = americanNPV - europeanNPV;
                final double diff = Math.abs(premium - expected[i]);
                if (diff > tol) {
                    fail("failed to reproduce high precision literature values"
                            + "\n    FP-Scheme: " + (i == 0 ? "FP-A" : "FP-B")
                            + "\n    r:         " + r
                            + "\n    (l,m,n):   (" + l + "," + m + "," + n + ")"
                            + "\n    diff:      " + diff
                            + "\n    tol:       " + tol
                            + "\n    expected:  " + expected[i]
                            + "\n    actual:    " + premium);
                }
            }
        }
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testQdEngineStandardExample}
     * (test-suite/americanoption.cpp). Andersen-Lake-Offengenden standard reference NPV with QdFpLegendreScheme(32,2,15,48).
     */
    @Test
    public void testQdEngineStandardExample() {
        QL.info("Testing Andersen, Lake and Offengenden standard example...");

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(1, Month.June, 2022);
        new Settings().setEvaluationDate(today);

        final double S = 100.0;
        final double K = 95.0;
        final double r = 0.075;
        final double q = 0.05;
        final double sigma = 0.25;
        final Date maturityDate = today.clone().addAssign(new Period(1, TimeUnit.Years));

        final BlackScholesMertonProcess bsProcess = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(S)),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, q, dc)),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, r, dc)),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, sigma, dc)));

        final StrikedTypePayoff payoff = new PlainVanillaPayoff(Option.Type.Put, K);
        final VanillaOption europeanOption = new VanillaOption(payoff, new EuropeanExercise(maturityDate));
        europeanOption.setPricingEngine(new AnalyticEuropeanEngine(bsProcess));

        final VanillaOption americanOption = new VanillaOption(payoff,
                new AmericanExercise(today, maturityDate));

        final QdFpAmericanEngine.FixedPointEquation[] schemes = {
                QdFpAmericanEngine.FixedPointEquation.FP_A,
                QdFpAmericanEngine.FixedPointEquation.FP_B
        };
        final double[] expected = { 0.2386475283369327, 0.2386596962737606 };

        for (int i = 0; i < 2; ++i) {
            americanOption.setPricingEngine(new QdFpAmericanEngine(bsProcess,
                    new QdFpLegendreScheme(32, 2, 15, 48), schemes[i]));
            final double calculated = americanOption.NPV() - europeanOption.NPV();
            final double tol = 7e-15;
            final double diff = Math.abs(calculated - expected[i]);
            if (diff > tol) {
                fail("failed to reproduce high precision test values"
                        + "\n    scheme: " + (i == 0 ? "FP-A" : "FP-B")
                        + "\n    diff:   " + diff
                        + "\n    tol:    " + tol
                        + "\n    expected: " + expected[i]
                        + "\n    actual:   " + calculated);
            }
        }
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testBulkQdFpAmericanEngine}
     * (test-suite/americanoption.cpp lines 1579-1685). Andersen-Lake-Offengenden
     * bulk RMSE cross-check between the fast / accurate / Gauss-Lobatto schemes.
     *
     * <p>Uses the abbreviated test grid (T={30,182,365}, rf 4 values, qy 4 values,
     * S 5 values, vol 3 values) — same as the active C++ code path. The original
     * paper's full grid (commented out in C++ as "takes too long") is not used.
     */
    @Test
    public void testBulkQdFpAmericanEngine() {
        QL.info("Testing Andersen, Lake and Offengenden bulk examples...");

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(1, Month.June, 2022);
        new Settings().setEvaluationDate(today);

        final SimpleQuote spot = new SimpleQuote(1.0);
        final SimpleQuote rRate = new SimpleQuote(0.0);
        final SimpleQuote qRate = new SimpleQuote(0.0);
        final SimpleQuote vol = new SimpleQuote(0.0);

        final int[] T = { 30, 182, 365 };
        final double[] rf = { 0.02, 0.04, 0.06, 0.1 };
        final double[] qy = { 0.0, 0.04, 0.08, 0.12 };
        final double[] S = { 25.0, 75.0, 100.0, 125.0, 200.0 };
        final double[] sig = { 0.1, 0.25, 0.6 };

        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Put, 100.0);

        final BlackScholesMertonProcess bsProcess = new BlackScholesMertonProcess(
                new Handle<Quote>(spot),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, qRate, dc)),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, rRate, dc)),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, vol, dc)));

        final QdFpAmericanEngine qdFpFastAmericanEngine = new QdFpAmericanEngine(
                bsProcess, QdFpAmericanEngine.fastScheme());
        final QdFpAmericanEngine qdFpAccurateAmericanEngine = new QdFpAmericanEngine(
                bsProcess, QdFpAmericanEngine.accurateScheme());
        final QdFpAmericanEngine qdFpGaussLobattoAmericanEngine = new QdFpAmericanEngine(
                bsProcess, new QdFpGaussLobattoScheme(3, 7, 1e-5));

        final org.jquantlib.math.statistics.IncrementalStatistics statsAccurate =
                new org.jquantlib.math.statistics.IncrementalStatistics();
        final org.jquantlib.math.statistics.IncrementalStatistics statsLobatto =
                new org.jquantlib.math.statistics.IncrementalStatistics();

        for (final int t : T) {
            final Date maturityDate = today.clone().addAssign(new Period(t, TimeUnit.Days));
            final VanillaOption option = new VanillaOption(payoff,
                    new AmericanExercise(today, maturityDate));

            for (final double rVal : rf) {
                rRate.setValue(rVal);
                for (final double qVal : qy) {
                    qRate.setValue(qVal);
                    for (final double vVal : sig) {
                        vol.setValue(vVal);
                        for (final double sVal : S) {
                            spot.setValue(sVal);

                            option.setPricingEngine(qdFpFastAmericanEngine);
                            final double fast = option.NPV();

                            option.setPricingEngine(qdFpAccurateAmericanEngine);
                            final double accurate = option.NPV();
                            statsAccurate.add(Math.abs(fast - accurate));

                            option.setPricingEngine(qdFpGaussLobattoAmericanEngine);
                            final double lobatto = option.NPV();
                            statsLobatto.add(Math.abs(accurate - lobatto));
                        }
                    }
                }
            }
        }

        final double tolStdDev = 1e-4;
        if (statsAccurate.standardDeviation() > tolStdDev) {
            org.junit.Assert.fail("failed to reproduce low RMSE with fast American engine"
                    + "\n    RMSE diff: " + statsAccurate.standardDeviation()
                    + "\n    tol      : " + tolStdDev);
        }

        if (statsLobatto.standardDeviation() > tolStdDev) {
            org.junit.Assert.fail("failed to reproduce low RMSE with fast Lobatto American engine"
                    + "\n    RMSE diff: " + statsLobatto.standardDeviation()
                    + "\n    tol      : " + tolStdDev);
        }

        final double tolMax = 2.5e-3;
        if (statsAccurate.max() > tolMax) {
            org.junit.Assert.fail("failed to reproduce low max deviation with fast American engine"
                    + "\n    max diff: " + statsAccurate.max()
                    + "\n    tol     : " + tolMax);
        }

        if (statsLobatto.max() > tolMax) {
            org.junit.Assert.fail("failed to reproduce low max deviation with fast Lobatto American engine"
                    + "\n    max diff: " + statsLobatto.max()
                    + "\n    tol     : " + tolMax);
        }
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testQdEngineWithLobattoIntegral}
     * (test-suite/americanoption.cpp lines 1687-1752). Cross-checks
     * {@link QdFpAmericanEngine} with {@code highPrecisionScheme()} against the
     * same engine wired with {@link QdFpGaussLobattoScheme} at (10, 30, 1e-10).
     *
     * <p>Self-consistency check: tolerance {@code 1e-11} on the NPV diff between
     * the two schemes, for both {@code FP_A} and {@code FP_B} fixed-point
     * equations, across spots near and bracketing the strike.
     */
    @Test
    public void testQdEngineWithLobattoIntegral() {
        QL.info("Testing Andersen, Lake and Offengenden with high precision Gauss-Lobatto integration...");

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(5, Month.November, 2022);
        new Settings().setEvaluationDate(today);

        final SimpleQuote spot = new SimpleQuote(36.0);
        final double K = 40.0;
        final double r = 0.075;
        final double q = 0.01;
        final double sigma = 0.40;
        final Date maturityDate = today.clone().addAssign(new Period(2, TimeUnit.Years));

        final BlackScholesMertonProcess bsProcess = new BlackScholesMertonProcess(
                new Handle<Quote>(spot),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, q, dc)),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, r, dc)),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, sigma, dc)));

        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(Option.Type.Put, K),
                new AmericanExercise(today, maturityDate));

        final QdFpAmericanEngine.FixedPointEquation[] schemes = {
                QdFpAmericanEngine.FixedPointEquation.FP_A,
                QdFpAmericanEngine.FixedPointEquation.FP_B
        };

        final QdFpGaussLobattoScheme gaussLobattoScheme = new QdFpGaussLobattoScheme(10, 30, 1e-10);

        final double[] spots = { 36.0, 40.0 - 1e-8, 40.0, 40.0 + 1e-8, 50.0 };

        for (final QdFpAmericanEngine.FixedPointEquation scheme : schemes) {
            final QdFpAmericanEngine highPrecisionEngine = new QdFpAmericanEngine(
                    bsProcess, QdFpAmericanEngine.highPrecisionScheme(), scheme);
            final QdFpAmericanEngine lobattoEngine = new QdFpAmericanEngine(
                    bsProcess, gaussLobattoScheme, scheme);

            for (final double s : spots) {
                spot.setValue(s);

                option.setPricingEngine(highPrecisionEngine);
                final double highPrecisionNPV = option.NPV();

                option.setPricingEngine(lobattoEngine);
                final double lobattoNPV = option.NPV();

                final double diff = Math.abs(lobattoNPV - highPrecisionNPV);
                final double tol = 1e-11;

                if (diff > tol || Double.isNaN(lobattoNPV)) {
                    org.junit.Assert.fail("failed to reproduce high precision American option values "
                            + "with QD+ fixed point and Lobatto integration"
                            + "\n    FP-Scheme: "
                            + ((scheme == QdFpAmericanEngine.FixedPointEquation.FP_A) ? "FP-A" : "FP-B")
                            + "\n    spot     : " + s
                            + "\n    diff     : " + diff
                            + "\n    tol      : " + tol);
                }
            }
        }
    }

    /** C++ americanoption.cpp:2074-2125: the holder can always exercise. */
    @Test
    public void testQdEnginesNotBelowExerciseValue() {
        QL.info("Testing that the QD+ and QD fixed-point engines are never worth less than immediate exercise...");
        checkNotBelowExerciseValue(new DeepInTheMoney[] {
                new DeepInTheMoney(Option.Type.Call, 60.0, -0.10, 0.06, 0.40, 10),
                new DeepInTheMoney(Option.Type.Call, 80.0, -0.05, 0.06, 0.20, 10),
                new DeepInTheMoney(Option.Type.Put, 140.0, 0.06, 0.00, 0.20, 10) },
                List.of(QdPlusAmericanEngine::new, QdFpAmericanEngine::new));
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testQdNegativeDividendYield}
     * (test-suite/americanoption.cpp lines 1754-1823). Cross-checks
     * {@link QdPlusAmericanEngine} + {@link QdFpAmericanEngine} engines versus
     * {@link FdBlackScholesVanillaEngine} for negative-dividend-yield inputs.
     *
     * <p>Tolerance: {@code 1.5e-2} for QdFp vs FD, {@code 7.5e-2} for QdPlus vs FD.
     */
    @Test
    public void testQdNegativeDividendYield() {
        QL.info("Testing Andersen, Lake and Offengenden with positive or zero interest rate "
                + "and negative dividend yield...");

        final DayCounter dc = new Actual365Fixed();
        final Date today = new Date(5, Month.December, 2022);
        new Settings().setEvaluationDate(today);
        final Date maturityDate = today.clone().addAssign(new Period(18, TimeUnit.Months));

        final double K = 90.0;
        final SimpleQuote spot = new SimpleQuote(100.0);
        final SimpleQuote qRate = new SimpleQuote(0.0);
        final SimpleQuote rRate = new SimpleQuote(0.0);

        final BlackScholesMertonProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(spot),
                new Handle<YieldTermStructure>(Utilities.flatRate(qRate, dc)),
                new Handle<YieldTermStructure>(Utilities.flatRate(rRate, dc)),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(0.4, dc)));

        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(Option.Type.Put, K),
                new AmericanExercise(today, maturityDate));

        final QdPlusAmericanEngine qdPlusEngine = new QdPlusAmericanEngine(process);
        final QdFpAmericanEngine qdFpEngine = new QdFpAmericanEngine(process);
        final FdBlackScholesVanillaEngine fdmEngine = new FdBlackScholesVanillaEngine(
                process, 800, 200, 0,
                org.jquantlib.methods.finitedifferences.schemes.FdmSchemeDesc.Douglas());

        final double[] rRates = { 0.025, 0.5, 0.0, 1e-6 };
        final double[] qRates = { -0.05, -0.1, -0.5, 0.0 };

        for (final double rVal : rRates) {
            rRate.setValue(rVal);
            for (final double qVal : qRates) {
                qRate.setValue(qVal);

                option.setPricingEngine(qdFpEngine);
                final double qdFpNPV = option.NPV();
                option.setPricingEngine(qdPlusEngine);
                final double qdPlusNPV = option.NPV();
                option.setPricingEngine(fdmEngine);
                final double fdmNPV = option.NPV();

                final double tol = 1.5e-2;
                final double diffFdmQdFp = Math.abs(fdmNPV - qdFpNPV);

                if (diffFdmQdFp > tol || Double.isNaN(diffFdmQdFp)) {
                    org.junit.Assert.fail("failed to reproduce QD+ fixed point values"
                            + "\n    r        : " + rVal
                            + "\n    q        : " + qVal
                            + "\n    diff     : " + diffFdmQdFp
                            + "\n    tol      : " + tol);
                }

                final double diffFdmQdPlus = Math.abs(fdmNPV - qdPlusNPV);
                if (diffFdmQdPlus > 5 * tol || Double.isNaN(diffFdmQdPlus)) {
                    org.junit.Assert.fail("failed to reproduce QD+ values"
                            + "\n    r        : " + rVal
                            + "\n    q        : " + qVal
                            + "\n    diff     : " + diffFdmQdPlus
                            + "\n    tol      : " + (5 * tol));
                }
            }
        }
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testBjerksundStenslandEuropeanGreeks}
     * (test-suite/americanoption.cpp:1825).
     *
     * <p>When early exercise is never optimal (dividendDiscount >= 1.0 and >= riskFreeDiscount),
     * the Bjerksund-Stensland engine should produce values equal to the European analytic engine.
     * This test cross-checks NPV + all Greeks (delta, strikeSensitivity, gamma, vega, theta,
     * thetaPerDay, rho, dividendRho) against AnalyticEuropeanEngine with tolerance 1000*QL_EPSILON.
     */
    @Test
    public void testBjerksundStenslandEuropeanGreeks() {
        QL.info("Testing Bjerksund-Stensland Greeks when early exercise is not optimal...");

        final Date today = new Date(5, Month.November, 2022);
        new Settings().setEvaluationDate(today);

        final SimpleQuote spot = new SimpleQuote(100);
        final double K = 105;
        final double sigma = 0.40;
        final Date maturityDate = today.add(new Period(724, TimeUnit.Days));

        final SimpleQuote qTS = new SimpleQuote(0.0);
        final SimpleQuote rTS = new SimpleQuote(0.0);

        final BlackScholesMertonProcess bsProcess = new BlackScholesMertonProcess(
                new Handle<Quote>(spot),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, qTS, new Actual365Fixed())),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, rTS, new Actual360())),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, sigma,
                        new Thirty360(Thirty360.Convention.European))));

        // testCaseSpecs: (type, r, q)
        final double[][] testCaseSpecs = {
                { 0, -0.05, 0.02 },   // Put with type=0
                { 1, 0.05, -0.025 }   // Call with type=1
        };

        final Exercise europeanExercise = new EuropeanExercise(maturityDate);
        final Exercise americanExercise = new AmericanExercise(today, maturityDate);

        final PricingEngine europeanEngine = new AnalyticEuropeanEngine(bsProcess);
        final PricingEngine bjerksundStenslandEngine = new BjerksundStenslandApproximationEngine(bsProcess);

        for (final double[] spec : testCaseSpecs) {
            final Option.Type type = (spec[0] == 0) ? Option.Type.Put : Option.Type.Call;
            qTS.setValue(spec[2]);
            rTS.setValue(spec[1]);

            final VanillaOption americanOption = new VanillaOption(new PlainVanillaPayoff(type, K), americanExercise);
            americanOption.setPricingEngine(bjerksundStenslandEngine);

            final VanillaOption europeanOption = new VanillaOption(new PlainVanillaPayoff(type, K), europeanExercise);
            europeanOption.setPricingEngine(europeanEngine);

            // 1000*QL_EPSILON percent
            final double tol = 10 * Math.ulp(1.0);

            assertCloseRel("npv", europeanOption.NPV(), americanOption.NPV(), tol);
            assertCloseRel("delta", europeanOption.delta(), americanOption.delta(), tol);
            assertCloseRel("strikeSensitivity", europeanOption.strikeSensitivity(),
                    americanOption.strikeSensitivity(), tol);
            assertCloseRel("gamma", europeanOption.gamma(), americanOption.gamma(), tol);
            assertCloseRel("vega", europeanOption.vega(), americanOption.vega(), tol);
            assertCloseRel("theta", europeanOption.theta(), americanOption.theta(), tol);
            assertCloseRel("thetaPerDay", europeanOption.thetaPerDay(), americanOption.thetaPerDay(), tol);
            assertCloseRel("rho", europeanOption.rho(), americanOption.rho(), tol);
            assertCloseRel("dividendRho", europeanOption.dividendRho(), americanOption.dividendRho(), tol);
        }
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testSingleBjerksundStenslandGreeks}
     * (test-suite/americanoption.cpp:2091).
     *
     * <p>Cross-checks all analytical Greeks computed by the BjerksundStenslandApproximationEngine
     * (Spanderen 2023 rewrite) against fixed expected values produced by C++ v1.42.1 for a single
     * (S=100, K=100, q=0.04, r=0.07, v=0.30, T=2y) American Call. Tolerance 1e6*QL_EPSILON.
     */
    @Test
    public void testSingleBjerksundStenslandGreeks() {
        QL.info("Testing a single Bjerksund-Stensland Greeks set...");

        final Date today = new Date(20, Month.January, 2023);
        new Settings().setEvaluationDate(today);

        final double s = 100;
        final double v = 0.3;
        final double q = 0.04;
        final double r = 0.07;

        final SimpleQuote spot = new SimpleQuote(s);
        final SimpleQuote vol = new SimpleQuote(v);
        final SimpleQuote qRate = new SimpleQuote(q);
        final SimpleQuote rRate = new SimpleQuote(r);

        final BlackScholesMertonProcess bsProcess = new BlackScholesMertonProcess(
                new Handle<Quote>(spot),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, qRate, new Actual365Fixed())),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, rRate, new Actual365Fixed())),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, vol, new Actual365Fixed())));

        final Date maturityDate = today.add(new Period(2, TimeUnit.Years));
        final Exercise exercise = new AmericanExercise(today, maturityDate);
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 100);

        final VanillaOption option = new VanillaOption(payoff, exercise);
        final BjerksundStenslandApproximationEngine engine = new BjerksundStenslandApproximationEngine(bsProcess);
        option.setPricingEngine(engine);

        final double npv = option.NPV();
        final double delta = option.delta();
        final double gamma = option.gamma();
        final double strikeSensitivity = option.strikeSensitivity();
        final double divRho = option.dividendRho();
        final double rho = option.rho();
        final double vega = option.vega();
        final double theta = option.theta();
        final double thetaPerDay = option.thetaPerDay();

        // Expected values from C++ v1.42.1 (americanoption.cpp:2141-2148).
        final double expectedNpv = 17.9251834488399169;
        final double expectedDelta = 0.590801845261082592;
        final double expectedGamma = 0.00825347110063545664;
        final double expectedStrikeSensitivity = -0.411550010772683383;
        final double expectedDivRho = -114.137818682236826;
        final double expectedRho = 80.4900013901554416;
        final double expectedVega = 49.2906331545933227;
        final double expectedTheta = -4.22540293840206704;

        final double tol = 1e6 * Math.ulp(1.0);

        assertCloseAbs("npv", expectedNpv, npv, tol);
        assertCloseAbs("delta", expectedDelta, delta, tol);
        assertCloseAbs("gamma", expectedGamma, gamma, tol);
        assertCloseAbs("strikeSensitivity", expectedStrikeSensitivity, strikeSensitivity, tol);
        assertCloseAbs("dividendRho", expectedDivRho, divRho, tol);
        assertCloseAbs("rho", expectedRho, rho, tol);
        assertCloseAbs("vega", expectedVega, vega, tol);
        assertCloseAbs("theta", expectedTheta, theta, tol);
        assertCloseAbs("thetaPerDay", expectedTheta / 365, thetaPerDay, tol);

        assertEquals("American", option.result("exerciseType"));
    }

    /**
     * Port of QuantLib v1.42.1 {@code AmericanOption::testBjerksundStenslandAmericanGreeks}
     * (test-suite/americanoption.cpp:1901).
     *
     * <p>Bumped-finite-difference Greeks cross-check on a 4-D grid of (rf x q x sig x S) for a
     * 2-D (type x T) outer loop. Each Greek (delta, gamma, strikeSensitivity, vega, theta,
     * rho, dividendRho) is compared against a numerical bump. Slowest test in the file
     * (~ 7680 leaf combinations) — kept faithful to C++.
     */
    @Test
    public void testBjerksundStenslandAmericanGreeks() {
        QL.info("Testing Bjerksund-Stensland American Greeks...");

        final Date today = new Date(5, Month.December, 2022);
        new Settings().setEvaluationDate(today);

        final SimpleQuote spot = new SimpleQuote(0);
        final SimpleQuote vol = new SimpleQuote(0);
        final SimpleQuote qRate = new SimpleQuote(0);
        final SimpleQuote rRate = new SimpleQuote(0);

        final BlackScholesMertonProcess bsProcess = new BlackScholesMertonProcess(
                new Handle<Quote>(spot),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, qRate, new Actual360())),
                new Handle<YieldTermStructure>(Utilities.flatRate(today, rRate, new Actual365Fixed())),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(today, vol,
                        new Thirty360(Thirty360.Convention.ISDA))));

        final BjerksundStenslandApproximationEngine bjerksundStenslandEngine =
                new BjerksundStenslandApproximationEngine(bsProcess);

        final double strike = 100;
        final Option.Type[] types = { Option.Type.Call, Option.Type.Put };
        final double[] rf = { 0.0, 0.02, 0.06, 0.1, 0.2 };
        final double[] qy = { 0.0, 0.08, 0.12 };
        final double[] sig = { 0.1, 0.2, 0.4, 1.0 };
        final double[] S = { 25, 50, 99.9, 110, 150, 200 };
        final int[] T = { 30, 182, 365, 1825 };

        final double f_d = 1e-5;
        final double f_g = 5e-5;
        final double f_q = 1e-6;

        for (final Option.Type type : types) {
            for (final int t : T) {
                final Date maturityDate = today.add(new Period(t, TimeUnit.Days));

                final Exercise stdExercise = new AmericanExercise(today, maturityDate);

                final VanillaOption option = new VanillaOption(new PlainVanillaPayoff(type, strike), stdExercise);
                option.setPricingEngine(bjerksundStenslandEngine);

                final VanillaOption strike_up = new VanillaOption(
                        new PlainVanillaPayoff(type, strike * (1 + f_d)), stdExercise);
                strike_up.setPricingEngine(bjerksundStenslandEngine);
                final VanillaOption strike_down = new VanillaOption(
                        new PlainVanillaPayoff(type, strike * (1 - f_d)), stdExercise);
                strike_down.setPricingEngine(bjerksundStenslandEngine);

                final Exercise dayUpExercise = new AmericanExercise(today,
                        maturityDate.add(new Period(1, TimeUnit.Days)));
                final Exercise dayDownExercise = new AmericanExercise(today,
                        maturityDate.add(new Period(-1, TimeUnit.Days)));
                final VanillaOption day_up = new VanillaOption(new PlainVanillaPayoff(type, strike), dayUpExercise);
                day_up.setPricingEngine(bjerksundStenslandEngine);
                final VanillaOption day_down = new VanillaOption(new PlainVanillaPayoff(type, strike), dayDownExercise);
                day_down.setPricingEngine(bjerksundStenslandEngine);

                for (final double rv : rf) {
                    rRate.setValue(rv);
                    for (final double qv : qy) {
                        qRate.setValue(qv);
                        for (final double v : sig) {
                            vol.setValue(v);
                            for (final double sv : S) {
                                spot.setValue(sv);

                                final double npv = option.NPV();
                                final double delta = option.delta();
                                final double gamma = option.gamma();
                                final double strikeSensitivity = option.strikeSensitivity();
                                final double dividendRho = option.dividendRho();
                                final double rho = option.rho();
                                final double vega = option.vega();
                                final double theta = option.theta();
                                final String exerciseType = (String) option.result("exerciseType");

                                // delta bump
                                spot.setValue(sv * (1 + f_d));
                                final double f2 = option.NPV();
                                spot.setValue(sv * (1 - f_d));
                                final double f1 = option.NPV();
                                spot.setValue(sv);
                                final double numDelta = (f2 - f1) / (2 * f_d * sv);
                                double error = Math.abs(delta - numDelta);
                                if (error > 5e-6) {
                                    fail("delta mismatch: type=" + type + " t=" + t + " s=" + sv
                                            + " q=" + qv + " r=" + rv + " v=" + v
                                            + " expected=" + numDelta + " got=" + delta + " err=" + error);
                                }

                                // gamma bump (centered 5-point)
                                spot.setValue(sv * (1 + 2 * f_g));
                                final double gp2 = option.NPV();
                                spot.setValue(sv * (1 + f_g));
                                final double gp1 = option.NPV();
                                spot.setValue(sv * (1 - f_g));
                                final double gm1 = option.NPV();
                                spot.setValue(sv * (1 - 2 * f_g));
                                final double gm2 = option.NPV();
                                spot.setValue(sv);
                                final double numGamma = (-gp2 + 16 * gp1 - 30 * npv + 16 * gm1 - gm2)
                                        / (12 * (f_g * sv) * (f_g * sv));
                                error = Math.abs(gamma - numGamma);
                                if (error > 1e-4 && t < 1000) {
                                    fail("gamma mismatch: type=" + type + " t=" + t + " s=" + sv
                                            + " q=" + qv + " r=" + rv + " v=" + v
                                            + " expected=" + numGamma + " got=" + gamma + " err=" + error);
                                }

                                // strikeSensitivity bump
                                final double k2 = strike_up.NPV();
                                final double k1 = strike_down.NPV();
                                final double numStrike = (k2 - k1) / (2 * f_d * strike);
                                error = Math.abs(strikeSensitivity - numStrike);
                                if (error > 5e-6) {
                                    fail("strikeSensitivity mismatch: type=" + type + " t=" + t + " s=" + sv
                                            + " q=" + qv + " r=" + rv + " v=" + v
                                            + " expected=" + numStrike + " got=" + strikeSensitivity
                                            + " err=" + error);
                                }

                                if (qv != 0.0) {
                                    qRate.setValue(qv + f_q);
                                    final double q2 = option.NPV();
                                    qRate.setValue(qv - f_q);
                                    final double q1 = option.NPV();
                                    qRate.setValue(qv);
                                    final double numDivRho = (q2 - q1) / (2 * f_q);
                                    error = Math.abs(dividendRho - numDivRho);
                                    if (error > 3e-2) {
                                        fail("dividendRho mismatch: type=" + type + " t=" + t + " s=" + sv
                                                + " q=" + qv + " r=" + rv + " v=" + v
                                                + " expected=" + numDivRho + " got=" + dividendRho
                                                + " err=" + error);
                                    }

                                    rRate.setValue(rv + f_q);
                                    final double r2 = option.NPV();
                                    rRate.setValue(rv - f_q);
                                    final double r1 = option.NPV();
                                    rRate.setValue(rv);
                                    final double numRho = (r2 - r1) / (2 * f_q);
                                    error = Math.abs(rho - numRho);
                                    if (error > 3e-2) {
                                        fail("rho mismatch: type=" + type + " t=" + t + " s=" + sv
                                                + " q=" + qv + " r=" + rv + " v=" + v
                                                + " expected=" + numRho + " got=" + rho + " err=" + error);
                                    }
                                }

                                // vega bump
                                vol.setValue(v + f_d);
                                final double v2 = option.NPV();
                                vol.setValue(v - f_d);
                                final double v1 = option.NPV();
                                vol.setValue(v);
                                final double numVega = (v2 - v1) / (2 * f_d);
                                error = Math.abs(vega - numVega);
                                if (error > 5e-4) {
                                    fail("vega mismatch: type=" + type + " t=" + t + " s=" + sv
                                            + " q=" + qv + " r=" + rv + " v=" + v
                                            + " expected=" + numVega + " got=" + vega + " err=" + error);
                                }

                                // theta bump (only for American exercise)
                                if ("American".equals(exerciseType)) {
                                    final double t2 = day_up.NPV();
                                    final double t1 = day_down.NPV();
                                    final double numTheta = 365 * (t1 - t2) / 2;
                                    error = Math.abs(theta - numTheta);
                                    final double thetaTol = (t < 60) ? 3.0 : 5e-4;
                                    if (error > thetaTol) {
                                        fail("theta mismatch: type=" + type + " t=" + t + " s=" + sv
                                                + " q=" + qv + " r=" + rv + " v=" + v
                                                + " expected=" + numTheta + " got=" + theta + " err=" + error);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * Faithful port of {@code test-suite/americanoption.cpp:732}
     * {@code BOOST_AUTO_TEST_CASE(testEscrowedVsSpotAmericanOption)}.
     *
     * <p>Compares the FD-Black-Scholes vanilla engine for an American option under the Spot vs Escrowed
     * cash-dividend model. With the volatility rescaled by {@code S/(S-D)}, the two models must agree on
     * both NPV and Delta within {@code 1e-2}.
     *
     * <p>Tolerance tier: loose ({@code 1e-2}) — matches C++ source.
     */
    @Test
    public void testEscrowedVsSpotAmericanOption() {
        System.out.println("::::: " + this.getClass().getSimpleName()
                + "#testEscrowedVsSpotAmericanOption :::::");
        System.out.println("Testing escrowed vs spot dividend model for American options...");

        final DayCounter dc = new Actual360();
        final Date today = new Date(27, Month.February, 2021);
        new Settings().setEvaluationDate(today);

        final SimpleQuote vol = new SimpleQuote(0.3);

        final GeneralizedBlackScholesProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)),
                new Handle<YieldTermStructure>(Utilities.flatRate(0.08, dc)),
                new Handle<YieldTermStructure>(Utilities.flatRate(0.04, dc)),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(vol, dc)));

        final Date maturityDate = today.add(new Period(12, TimeUnit.Months));
        final Date divDate = today.add(new Period(10, TimeUnit.Months));
        final double divAmount = 10.0;

        final DividendSchedule dividends = new DividendSchedule();
        dividends.add(new FixedDividend(divAmount, divDate));

        final double strike = 100.0;
        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(Option.Type.Call, strike),
                new AmericanExercise(today, maturityDate));

        // Spot dividend model — equivalent C++:
        //   MakeFdBlackScholesVanillaEngine(process).withTGrid(100).withXGrid(400)
        //     .withCashDividends(dividendDates, dividendAmounts)
        //     .withCashDividendModel(FdBlackScholesVanillaEngine::Spot)
        // (The C++ test omits .withCashDividendModel(...) for the first engine,
        //  which defaults to Spot — same as the Java ctor here.)
        option.setPricingEngine(
                new FdBlackScholesVanillaEngine(process, dividends, 100, 400, 0, FdmSchemeDesc.Douglas()));

        final double spotNpv = option.NPV();
        final double spotDelta = option.delta();

        // Rescale vol per C++: vol = (S/(S-D)) * vol = (100/90)*0.3
        vol.setValue(100.0 / 90.0 * 0.3);

        option.setPricingEngine(
                new FdBlackScholesVanillaEngine(process, dividends, null, 100, 400, 0, FdmSchemeDesc.Douglas(), false,
                        -Constants.NULL_REAL, FdBlackScholesVanillaEngine.CashDividendModel.Escrowed));

        final double escrowedNpv = option.NPV();
        final double escrowedDelta = option.delta();

        final double diffNpv = Math.abs(escrowedNpv - spotNpv);
        final double tol = 1e-2;

        if (diffNpv > tol) {
            fail("failed to compare American option NPV with escrowed and spot dividend model"
                    + " escrowed=" + escrowedNpv + " spot=" + spotNpv + " diff=" + diffNpv + " tol=" + tol);
        }

        final double diffDelta = Math.abs(escrowedDelta - spotDelta);
        if (diffDelta > tol) {
            fail("failed to compare American option Delta with escrowed and spot dividend model"
                    + " escrowed=" + escrowedDelta + " spot=" + spotDelta + " diff=" + diffDelta + " tol=" + tol);
        }
    }

    /**
     * Faithful port of {@code test-suite/americanoption.cpp:803}
     * {@code BOOST_AUTO_TEST_CASE(testTodayIsDividendDate)}.
     *
     * <p>Verifies the FD Black-Scholes vanilla engine when the evaluation date coincides with a dividend
     * date. In that case the stopping-time of the first step condition is exactly 0.0, and the C++
     * {@code Fdm1DimSolver::thetaAt(...)} returns {@code Null<Real>()} so that
     * {@code OneAssetOption::theta()} raises QL_REQUIRE. Java mirrors via
     * {@link org.jquantlib.math.Constants#NULL_REAL}: {@code option.theta()} must throw.
     *
     * <p>Then the dividend date is shifted by one day; both NPV and theta must be well-defined and the
     * Spot vs Escrowed models must agree on NPV to {@code 5e-2}.
     *
     * <p>Tolerance tier: loose ({@code 5e-2}) — matches C++ source.
     */
    @Test
    public void testTodayIsDividendDate() {
        System.out.println("::::: " + this.getClass().getSimpleName()
                + "#testTodayIsDividendDate :::::");
        System.out.println("Testing escrowed vs spot dividend model on dividend dates for American options...");

        final DayCounter dc = new Actual360();
        final Date today = new Date(27, Month.February, 2021);
        new Settings().setEvaluationDate(today);

        final SimpleQuote vol = new SimpleQuote(0.3);

        final GeneralizedBlackScholesProcess process = new BlackScholesMertonProcess(
                new Handle<Quote>(new SimpleQuote(100.0)),
                new Handle<YieldTermStructure>(Utilities.flatRate(0.05, dc)),
                new Handle<YieldTermStructure>(Utilities.flatRate(0.07, dc)),
                new Handle<BlackVolTermStructure>(Utilities.flatVol(vol, dc)));

        final Date maturityDate = today.add(new Period(12, TimeUnit.Months));
        final Date divDate1 = today.clone();
        final Date divDate2 = today.add(new Period(11, TimeUnit.Months));
        final double divAmount = 5.0;

        DividendSchedule dividends = new DividendSchedule();
        dividends.add(new FixedDividend(divAmount, divDate1));
        dividends.add(new FixedDividend(divAmount, divDate2));

        final double strike = 90.0;
        final VanillaOption option = new VanillaOption(
                new PlainVanillaPayoff(Option.Type.Put, strike),
                new AmericanExercise(today, maturityDate));

        // --- spot engine (today == divDate[0]) — theta() must throw
        PricingEngine spotEngine = new FdBlackScholesVanillaEngine(
                process, dividends, 100, 400, 0, FdmSchemeDesc.Douglas());
        option.setPricingEngine(spotEngine);

        double spotNpv = option.NPV();
        final double spotDelta = option.delta();
        try {
            option.theta();
            fail("option.theta() must throw when today is a dividend date (spot engine)");
        } catch (final RuntimeException expected) {
            // matches C++ BOOST_CHECK_THROW(option.theta(), QuantLib::Error)
        }

        vol.setValue(100.0 / 95.0 * 0.3);

        PricingEngine escrowedEngine = new FdBlackScholesVanillaEngine(
                process, dividends, null, 100, 400, 0, FdmSchemeDesc.Douglas(), false, -Constants.NULL_REAL,
                FdBlackScholesVanillaEngine.CashDividendModel.Escrowed);
        option.setPricingEngine(escrowedEngine);

        double escrowedNpv = option.NPV();
        final double escrowedDelta = option.delta();
        try {
            option.theta();
            fail("option.theta() must throw when today is a dividend date (escrowed engine)");
        } catch (final RuntimeException expected) {
            // matches C++ BOOST_CHECK_THROW(option.theta(), QuantLib::Error)
        }

        double diffNpv = Math.abs(escrowedNpv - spotNpv);
        final double tol = 5e-2;

        if (diffNpv > tol) {
            fail("failed to compare American option NPV with escrowed and spot dividend model"
                    + " escrowed=" + escrowedNpv + " spot=" + spotNpv + " diff=" + diffNpv + " tol=" + tol);
        }

        final double diffDelta = Math.abs(escrowedDelta - spotDelta);
        if (diffDelta > tol) {
            fail("failed to compare American option Delta with escrowed and spot dividend model"
                    + " escrowed=" + escrowedDelta + " spot=" + spotDelta + " diff=" + diffDelta + " tol=" + tol);
        }

        // --- shift the first dividend by one day; theta() should now succeed
        final Date divDate1Shifted = today.add(1);
        dividends = new DividendSchedule();
        dividends.add(new FixedDividend(divAmount, divDate1Shifted));
        dividends.add(new FixedDividend(divAmount, divDate2));

        spotEngine = new FdBlackScholesVanillaEngine(
                process, dividends, 100, 400, 0, FdmSchemeDesc.Douglas());
        escrowedEngine = new FdBlackScholesVanillaEngine(
                process, dividends, null, 100, 400, 0, FdmSchemeDesc.Douglas(), false, -Constants.NULL_REAL,
                FdBlackScholesVanillaEngine.CashDividendModel.Escrowed);

        vol.setValue(0.3);
        option.setPricingEngine(spotEngine);
        spotNpv = option.NPV();

        vol.setValue(100.0 / 95.0 * 0.3);
        option.setPricingEngine(escrowedEngine);
        escrowedNpv = option.NPV();
        try {
            option.theta();
        } catch (final RuntimeException unexpected) {
            fail("option.theta() must not throw when no dividend on today: " + unexpected);
        }

        diffNpv = Math.abs(escrowedNpv - spotNpv);
        if (diffNpv > tol) {
            fail("failed to compare American option NPV (post-shift) with escrowed and spot dividend model"
                    + " escrowed=" + escrowedNpv + " spot=" + spotNpv + " diff=" + diffNpv + " tol=" + tol);
        }
    }

    private static void assertCloseRel(final String name, final double expected, final double actual,
            final double tol) {
        assertEquals(name, expected, actual, tol * Math.max(Math.abs(expected), Math.abs(actual)));
    }

    private static void assertCloseAbs(final String name, final double expected, final double actual,
            final double tol) {
        assertTight(name, expected, actual, tol);
    }
}
