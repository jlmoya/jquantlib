/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.cashflows;

import org.jquantlib.cashflow.AnalyticHaganPricer;
import org.jquantlib.cashflow.GFunctionFactory;
import org.jquantlib.cashflow.NumericHaganPricer;
import org.jquantlib.instruments.Option;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

/**
 * {@link AnalyticHaganPricer} and {@link NumericHaganPricer} against C++, for each model of the yield curve. The cases
 * of {@code test-suite/cms.cpp}, which compare the two with each other, are in {@link CmsTest}.
 */
public class HaganPricerTest {

    /**
     * 1e-8 relative: normal volatilities let the integral cross a rate of zero, where the G function is 0/0. Next to it
     * the prices of C++ itself move by up to 3.9e-7 when the curve changes by its last bit.
     */
    private static final double INTEGRAL_ACROSS_ZERO = 1e-8;

    @Test
    public void testRefineIntegrationLeavesValueAndLimitsAlone() {
        final NumericHaganPricer pricer = new NumericHaganPricer(new Handle<>(),
                GFunctionFactory.YieldCurveModel.Standard, new Handle<>(new SimpleQuote(0.01)));
        final NumericHaganPricer.ConundrumIntegrand f = new NumericHaganPricer.ConundrumIntegrand(
                null, null, 1.0, 0.03, 0.02, Option.Type.Call);
        final double upper = pricer.upperLimit();
        // QuantLib v1.44.1 conundrumpricer.cpp:397-408 never evaluates the integrand.
        assertEquals(0.125, pricer.refineIntegration(0.125, f), 0.0);
        assertEquals(upper, pricer.upperLimit(), 0.0);
    }

    @Test
    public void testAnalyticHaganPricer() {
        CmsPricerCases.check("Analytic ", 1e-12, (model, market) -> new AnalyticHaganPricer(market.volatility(),
                GFunctionFactory.YieldCurveModel.valueOf(model), market.reversion()));
    }

    @Test
    public void testNumericHaganPricer() {
        CmsPricerCases.check("Numeric ", INTEGRAL_ACROSS_ZERO, (model, market) -> new NumericHaganPricer(
                market.volatility(), GFunctionFactory.YieldCurveModel.valueOf(model), market.reversion()));
    }

    @Test
    public void testNumericHaganPricerWithPrecisionAndHardUpperLimit() {
        CmsPricerCases.check("Precise ", INTEGRAL_ACROSS_ZERO, (model, market) -> new NumericHaganPricer(
                market.volatility(), GFunctionFactory.YieldCurveModel.valueOf(model), market.reversion(),
                0.0, 1.0, 1.0e-10, 0.3));
    }
}
