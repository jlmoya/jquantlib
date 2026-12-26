package org.jquantlib.testsuite.pricingengines.vanilla;

import java.util.function.Supplier;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.model.equity.HestonModel;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine.ComplexLogFormula;
import org.jquantlib.pricingengines.vanilla.AnalyticHestonEngine.Integration;
import org.jquantlib.processes.HestonProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.json.JSONObject;
import org.junit.Test;

public class HestonStaticCalculationTest {
    @Test
    @SuppressWarnings("deprecation")
    public void explicitDiscountsAndIntegration() {
        final ReferenceReader reference = ReferenceReader.load("pricingengines/vanilla/heston_static_calculation");
        final ReferenceCheck check = new ReferenceCheck();
        final Date today = new Date(16, 9, 2015);
        final HestonProcess process = new HestonProcess(
                new Handle<>(new FlatForward(today, 0.03, new Actual365Fixed())),
                new Handle<>(new FlatForward(today, 0.01, new Actual365Fixed())),
                new Handle<>(new SimpleQuote(100.0)), 0.04, 1.5, 0.05, 0.35, -0.6);
        final AnalyticHestonEngine engine = new AnalyticHestonEngine(new HestonModel(process),
                ComplexLogFormula.Gatheral, Integration.gaussLaguerre(64), 1e-25, -0.3);
        final Integration integration = Integration.gaussLaguerre(128);
        for ( final ComplexLogFormula formula : ComplexLogFormula.values() ) {
            for ( final Option.Type type : Option.Type.values() ) {
                final String name = formula.name() + type.name();
                final Object expected = reference.getCase(name).expectedRaw();
                final Supplier< AnalyticHestonEngine.Calculation > calculate = () ->
                        AnalyticHestonEngine.doCalculation(0.96, 0.98, 100., 107., 1.25, 1.5, 0.05, 0.35, 0.04, -0.6,
                                new PlainVanillaPayoff(type, 110.), integration, formula,
                                formula == ComplexLogFormula.Gatheral ? null : engine);
                if ( expected instanceof final JSONObject result ) {
                    final var actual = calculate.get();
                    check.value(name, result.get("value"), actual::value);
                    check.same(name, result.get("evaluations"), actual::evaluations);
                } else {
                    check.error(name, expected, calculate::get);
                }
            }
        }
        check.assertNoDifference();
    }
}
