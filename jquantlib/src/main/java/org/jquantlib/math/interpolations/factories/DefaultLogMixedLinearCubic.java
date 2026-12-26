package org.jquantlib.math.interpolations.factories;

import org.jquantlib.math.interpolations.CubicInterpolation.DerivativeApprox;
import org.jquantlib.math.interpolations.MixedLinearCubicInterpolation.Behavior;

/** @deprecated QuantLib recommends {@link KrugerLogMixedLinearCubic}, which disables the monotonicity filter. */
@Deprecated(since = "1.42")
public class DefaultLogMixedLinearCubic extends LogMixedLinearCubic {
    public DefaultLogMixedLinearCubic(final int n) {
        this(n, Behavior.ShareRanges);
    }

    public DefaultLogMixedLinearCubic(final int n, final Behavior behavior) {
        super(n, behavior, DerivativeApprox.Kruger);
    }
}
