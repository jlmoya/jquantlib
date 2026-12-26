package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Frequency;

/**
 * Term structure with an added spread on the zero yield rate.
 * <p>
 * Mirrors C++ QuantLib v1.44.1 {@code ql/termstructures/yield/zerospreadedtermstructure.hpp:48-98}.
 */
public class ZeroSpreadedTermStructure extends RelativeDerivedZeroYieldStructure {

    //
    // private fields
    //

    private final Handle< Quote > spread;
    private final Compounding comp;
    private final Frequency freq;

    //
    // public constructors
    //

    /**
     * @param dc is ignored, as in C++: the day counter is that of the original curve
     */
    public ZeroSpreadedTermStructure(final Handle< YieldTermStructure > h, final Handle< Quote > spread,
            final Compounding comp, final Frequency freq, final DayCounter dc) {
        this(h, spread, comp, freq);
    }

    public ZeroSpreadedTermStructure(final Handle< YieldTermStructure > h, final Handle< Quote > spread,
            final Compounding comp, final Frequency freq) {
        super(h);
        this.spread = spread;
        this.comp = comp;
        this.freq = freq;
        this.spread.addObserver(this);
    }

    /**
     * Convenience constructor matching the most common C++ defaults ({@code Compounding.Continuous},
     * {@code Frequency.NoFrequency}).
     */
    public ZeroSpreadedTermStructure(final Handle< YieldTermStructure > h, final Handle< Quote > spread) {
        this(h, spread, Compounding.Continuous, Frequency.NoFrequency);
    }

    //
    // overrides ZeroYieldStructure
    //

    @Override
    protected double zeroYieldImpl(final double t) {
        final InterestRate zeroRate = originalCurve.currentLink().zeroRate(t, comp, freq, true);
        final InterestRate spreadedRate = new InterestRate(zeroRate.rate() + spread.currentLink().value(),
                zeroRate.dayCounter(), zeroRate.compounding(), zeroRate.frequency());
        return spreadedRate.equivalentRate(Compounding.Continuous, Frequency.NoFrequency, t).rate();
    }

}
