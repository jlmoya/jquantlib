package org.jquantlib.testsuite;

import java.util.List;

import org.jquantlib.experimental.fx.DeltaVolQuote;
import org.jquantlib.indexes.ibor.Tona;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.MixedLinearCubicInterpolation.Behavior;
import org.jquantlib.math.interpolations.factories.DefaultLogCubic;
import org.jquantlib.math.interpolations.factories.DefaultLogMixedLinearCubic;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.finitedifferences.DPlusDMinus;
import org.jquantlib.methods.finitedifferences.ImplicitEuler;
import org.jquantlib.methods.finitedifferences.TridiagonalOperator;
import org.jquantlib.pricingengines.BlackDeltaPremiumAdjustedMaxStrikeClass;
import org.jquantlib.pricingengines.BlackDeltaPremiumAdjustedSolverClass;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.junit.Test;

@SuppressWarnings("deprecation")
public class DeprecatedApiTest {
    private final ReferenceReader ref = ReferenceReader.load("deprecated_api");
    private final ReferenceCheck check = new ReferenceCheck();

    @Test
    public void interpolationFactories() {
        sample("cubic", new DefaultLogCubic());
        sample("shared", new DefaultLogMixedLinearCubic(2));
        sample("split", new DefaultLogMixedLinearCubic(2, Behavior.SplitRanges));
        check.assertNoDifference();
    }

    private void sample(final String name, final Interpolation.Interpolator factory) {
        final Array x = new Array(new double[]{0, 1, 2, 3, 4, 5});
        final Array y = new Array(new double[]{1, 1.4, 1.8, 1.6, 1.1, 1.2});
        final Interpolation f = factory.interpolate(x, y);
        check.values(name, ref.getCase(name).expectedArray(),
                () -> new double[]{f.op(0.25), f.op(1.5), f.op(2.25), f.op(3.75), f.op(4.5)});
    }

    @Test
    public void premiumAdjustedFunctions() {
        for (final Option.Type type : new Option.Type[]{Option.Type.Call, Option.Type.Put}) {
            final String name = type == Option.Type.Call ? "call" : "put";
            final var solve = new BlackDeltaPremiumAdjustedSolverClass(type, DeltaVolQuote.DeltaType.PaSpot,
                    1.2, 0.96, 0.98, 0.2, 0.25);
            final var maximum = new BlackDeltaPremiumAdjustedMaxStrikeClass(type, DeltaVolQuote.DeltaType.PaSpot,
                    1.2, 0.96, 0.98, 0.2);
            check.values(name, ref.getCase(name).expectedArray(), () -> new double[]{solve.op(1.3), maximum.op(1.3)});
        }
        check.assertNoDifference();
    }

    @Test
    public void indexAlias() {
        check.same("alias", ref.getCase("alias").expectedString(), new Tona()::name);
        check.assertNoDifference();
    }

    @Test
    public void finiteDifferences() {
        final TridiagonalOperator op = new DPlusDMinus(5, 0.5);
        final Array a = new Array(new double[]{1., 2., 4., 6., 9.});
        final Array derivative = op.applyTo(a);
        final var scheme = new ImplicitEuler<>(op, List.of());
        scheme.setStep(0.01);
        final Array result = scheme.step(a, 0.5);
        for (int i = 0; i < a.size(); ++i) {
            final int j = i;
            check.value("derivative " + i, ref.getCase("derivative").expectedArray().get(i), () -> derivative.get(j));
            check.value("implicit " + i, ref.getCase("implicit").expectedArray().get(i), () -> result.get(j));
        }
        check.assertNoDifference();
    }
}
