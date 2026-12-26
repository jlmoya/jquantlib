package org.jquantlib.math.interpolations.factories;

import org.jquantlib.math.interpolations.CubicInterpolation.DerivativeApprox;

/** @deprecated QuantLib recommends {@link KrugerLog}, which disables the monotonicity filter. */
@Deprecated(since = "1.42")
public class DefaultLogCubic extends LogCubic {
    public DefaultLogCubic() {
        super(DerivativeApprox.Kruger);
    }
}
