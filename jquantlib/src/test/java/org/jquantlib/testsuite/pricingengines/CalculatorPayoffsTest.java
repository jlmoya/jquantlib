/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines;

import java.util.function.Supplier;

import org.jquantlib.instruments.AssetOrNothingPayoff;
import org.jquantlib.instruments.CashOrNothingPayoff;
import org.jquantlib.instruments.GapPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PercentageStrikePayoff;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.StrikedTypePayoff;
import org.jquantlib.instruments.SuperFundPayoff;
import org.jquantlib.instruments.SuperSharePayoff;
import org.jquantlib.instruments.VanillaForwardPayoff;
import org.jquantlib.pricingengines.BachelierCalculator;
import org.jquantlib.pricingengines.BlackCalculator;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

/**
 * The payoffs that the two calculators know, and the words with which they refuse the others. Reference:
 * {@code migration-harness/cpp/probes/pricingengines/calculator_payoffs_probe.cpp}.
 */
public class CalculatorPayoffsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("pricingengines/calculator_payoffs");

    private final ReferenceCheck check = new ReferenceCheck();

    @Test
    public void payoffs() {
        for (final Option.Type type : new Option.Type[] {Option.Type.Call, Option.Type.Put}) {
            final String name = type == Option.Type.Call ? " call" : " put";
            compare("plain" + name, new PlainVanillaPayoff(type, 100.0));
            compare("cash" + name, new CashOrNothingPayoff(type, 100.0, 10.0));
            compare("asset" + name, new AssetOrNothingPayoff(type, 100.0));
            compare("gap" + name, new GapPayoff(type, 100.0, 95.0));
            compare("percentage" + name, new PercentageStrikePayoff(type, 1.1));
            compare("forward" + name, new VanillaForwardPayoff(type, 100.0));
        }
        compare("super fund", new SuperFundPayoff(100.0, 110.0));
        compare("super share", new SuperSharePayoff(100.0, 110.0, 5.0));
        check.assertNoDifference();
    }

    private void compare(final String name, final StrikedTypePayoff payoff) {
        compareOne("Black, " + name, () -> {
            final BlackCalculator c = new BlackCalculator(payoff, 103.0, 0.25, 0.97);
            return new double[] {c.value(), c.alpha(), c.beta(), c.deltaForward()};
        });
        compareOne("Bachelier, " + name, () -> {
            final BachelierCalculator c = new BachelierCalculator(payoff, 103.0, 25.0, 0.97);
            return new double[] {c.value(), c.alpha(), c.beta(), c.deltaForward()};
        });
    }

    private void compareOne(final String name, final Supplier<double[]> calculated) {
        final Object cpp = REFERENCE.getCase(name).expectedRaw();
        if (cpp instanceof String) {
            check.error(name, cpp, calculated::get);
        } else {
            check.values(name, cpp, calculated);
        }
    }
}
