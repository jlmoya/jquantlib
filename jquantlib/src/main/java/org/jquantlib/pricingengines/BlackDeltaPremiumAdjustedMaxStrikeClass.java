package org.jquantlib.pricingengines;

import org.jquantlib.experimental.fx.DeltaVolQuote;
import org.jquantlib.instruments.Option;
import org.jquantlib.math.Ops;

/** @deprecated Obsolete premium-adjusted strike helper from QuantLib. */
@Deprecated(since = "1.40")
public class BlackDeltaPremiumAdjustedMaxStrikeClass implements Ops.DoubleOp {
    private final BlackDeltaCalculator calculator;
    private final double stdDev;

    public BlackDeltaPremiumAdjustedMaxStrikeClass(final Option.Type type, final DeltaVolQuote.DeltaType deltaType,
            final double spot, final double domesticDiscount, final double foreignDiscount,
            final double stdDev) {
        calculator = new BlackDeltaCalculator(type, deltaType, spot, domesticDiscount, foreignDiscount, stdDev);
        this.stdDev = stdDev;
    }

    @Override
    public double op(final double strike) {
        return calculator.cumD2(strike) * stdDev - calculator.nD2(strike);
    }
}
