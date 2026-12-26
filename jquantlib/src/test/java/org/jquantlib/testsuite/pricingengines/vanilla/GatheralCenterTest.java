package org.jquantlib.testsuite.pricingengines.vanilla;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine.ComplexLogFormula;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine.Integration;
import org.jquantlib.testsuite.util.Tolerance;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;

@RunWith(Parameterized.class)
public class GatheralCenterTest {

    private record Center(double sigma, double mac, double linux, double relativeBound) {}

    private final Center center;

    public GatheralCenterTest(final Center center) {
        this.center = center;
    }

    @Parameterized.Parameters
    public static List<Center> centers() {
        // QuantLib v1.44.1 ql/pricingengines/vanilla/analytichestonengine.cpp:112-138
        // selects the standard Gatheral expression only "if (sigma_ > 1e-5)".
        // Native prices from cpp.1.tsv (macOS) and native-0.1.tsv (Linux), order 128.
        final double cutoff = 1e-5;
        return List.of(
                new Center(0.3, 6.0446455230468104, 6.0446455230468104, 0.0),
                new Center(0.01, 6.64348336853147, 6.643483368531875, Tolerance.TIGHT_REL),
                // steps.1.tsv: kappa one ULP down moves the macOS price by -1.62856e-11 (2.448e-12 relative).
                new Center(0.001, 6.653478655840587, 6.6534786557894847, 2.2e-12),
                // The two C++ centers differ by 1.19321e-9 (1.793e-10 relative).
                new Center(0.0001, 6.6544483670008816, 6.6544483658076743, 1.3e-10),
                // The two C++ centers differ by 1.17673e-8 (1.768e-9 relative).
                new Center(0.00002, 6.6545343923020113, 6.6545343805346988, 1.3e-9),
                new Center(cutoff, 6.6545450415756946, 6.6545450415756946, 0.0),
                new Center(Math.nextDown(cutoff), 6.6545450415756946, 6.6545450415756946, 0.0),
                // native-1.1.tsv: kappa one ULP down moves the Linux price by -4.01460e-8 (6.033e-9 relative).
                // Moving sigma down would cross the cutoff and switch formulas.
                new Center(Math.nextUp(cutoff), 6.6545448157966192, 6.6545446317609205, 3.4e-9));
    }

    @Test
    @SuppressWarnings("deprecation")
    public void explicitGatheralCall() {
        final var result = AnalyticHestonEngine.doCalculation(
                0.97, 0.99, 100.0, 105.0, 1.0, 1.5, 0.04, center.sigma(), 0.04, -0.7,
                new PlainVanillaPayoff(Option.Type.Call, 105.0), Integration.gaussLaguerre(128),
                ComplexLogFormula.Gatheral, null);
        // analytichestonengine.cpp:812-834 adds "integration.numberOfEvaluations()" for each of p1 and p2.
        final String label = "sigma=" + center.sigma();
        assertEquals(label + " evaluations", 256, result.evaluations());
        final double price = result.value();
        final double nearest = Math.abs(price - center.mac()) <= Math.abs(price - center.linux())
                ? center.mac() : center.linux();
        assertEquals(label + " price", nearest, price, center.relativeBound() * nearest);
    }
}
