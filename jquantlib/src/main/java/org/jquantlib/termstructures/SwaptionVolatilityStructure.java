package org.jquantlib.termstructures;

import org.jquantlib.QL;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Rounding;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.VolatilityTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Swaption-volatility structure.
 * <p>
 * The option is given as a tenor, a date or a time, the swap as a tenor or a length in years. Volatilities are assumed
 * to be expressed on an annual basis.
 */
public abstract class SwaptionVolatilityStructure extends VolatilityTermStructure {

    /**
     * Term structures built this way must manage their own reference date by overriding {@link #referenceDate()}.
     */
    public SwaptionVolatilityStructure(final DayCounter dc, final BusinessDayConvention bdc) {
        super(null, bdc, dc);
    }

    public SwaptionVolatilityStructure(final Date referenceDate, final Calendar calendar, final DayCounter dc,
            final BusinessDayConvention bdc) {
        super(referenceDate, calendar, bdc, dc);
    }

    public SwaptionVolatilityStructure(final int settlementDays, final Calendar calendar, final DayCounter dc,
            final BusinessDayConvention bdc) {
        super(settlementDays, calendar, bdc, dc);
    }

    //
    // volatility
    //

    /** The volatility for a given option tenor and swap tenor, which must be in range. */
    public double volatility(final Period optionTenor, final Period swapTenor, final double strike) {
        return volatility(optionTenor, swapTenor, strike, false);
    }

    public double volatility(final Period optionTenor, final Period swapTenor, final double strike,
            final boolean extrapolate) {
        return volatility(optionDateFromTenor(optionTenor), swapTenor, strike, extrapolate);
    }

    /** The volatility for a given option tenor and swap length, which must be in range. */
    public double volatility(final Period optionTenor, final double swapLength, final double strike) {
        return volatility(optionTenor, swapLength, strike, false);
    }

    public double volatility(final Period optionTenor, final double swapLength, final double strike,
            final boolean extrapolate) {
        return volatility(optionDateFromTenor(optionTenor), swapLength, strike, extrapolate);
    }

    /** The volatility for a given option date and swap tenor, which must be in range. */
    public double volatility(final Date optionDate, final Period swapTenor, final double strike) {
        return volatility(optionDate, swapTenor, strike, false);
    }

    public double volatility(final Date optionDate, final Period swapTenor, final double strike,
            final boolean extrapolate) {
        checkSwapTenor(swapTenor, extrapolate);
        checkRange(optionDate, extrapolate);
        checkStrike(strike, extrapolate);
        return volatilityImpl(optionDate, swapTenor, strike);
    }

    /** The volatility for a given option date and swap length, which must be in range. */
    public double volatility(final Date optionDate, final double swapLength, final double strike) {
        return volatility(optionDate, swapLength, strike, false);
    }

    public double volatility(final Date optionDate, final double swapLength, final double strike,
            final boolean extrapolate) {
        checkSwapTenor(swapLength, extrapolate);
        checkRange(optionDate, extrapolate);
        checkStrike(strike, extrapolate);
        return volatilityImpl(timeFromReference(optionDate), swapLength, strike);
    }

    /** The volatility for a given option time and swap tenor, which must be in range. */
    public double volatility(final double optionTime, final Period swapTenor, final double strike) {
        return volatility(optionTime, swapTenor, strike, false);
    }

    public double volatility(final double optionTime, final Period swapTenor, final double strike,
            final boolean extrapolate) {
        checkSwapTenor(swapTenor, extrapolate);
        checkRange(optionTime, extrapolate);
        checkStrike(strike, extrapolate);
        return volatilityImpl(optionTime, swapLength(swapTenor), strike);
    }

    /** The volatility for a given option time and swap length, which must be in range. */
    public double volatility(final double optionTime, final double swapLength, final double strike) {
        return volatility(optionTime, swapLength, strike, false);
    }

    public double volatility(final double optionTime, final double swapLength, final double strike,
            final boolean extrapolate) {
        checkSwapTenor(swapLength, extrapolate);
        checkRange(optionTime, extrapolate);
        checkStrike(strike, extrapolate);
        return volatilityImpl(optionTime, swapLength, strike);
    }

    //
    // Black variance
    //

    /** The Black variance for a given option tenor and swap tenor, which must be in range. */
    public double blackVariance(final Period optionTenor, final Period swapTenor, final double strike) {
        return blackVariance(optionTenor, swapTenor, strike, false);
    }

    public double blackVariance(final Period optionTenor, final Period swapTenor, final double strike,
            final boolean extrapolate) {
        return blackVariance(optionDateFromTenor(optionTenor), swapTenor, strike, extrapolate);
    }

    /** The Black variance for a given option tenor and swap length, which must be in range. */
    public double blackVariance(final Period optionTenor, final double swapLength, final double strike) {
        return blackVariance(optionTenor, swapLength, strike, false);
    }

    public double blackVariance(final Period optionTenor, final double swapLength, final double strike,
            final boolean extrapolate) {
        return blackVariance(optionDateFromTenor(optionTenor), swapLength, strike, extrapolate);
    }

    /** The Black variance for a given option date and swap tenor, which must be in range. */
    public double blackVariance(final Date optionDate, final Period swapTenor, final double strike) {
        return blackVariance(optionDate, swapTenor, strike, false);
    }

    public double blackVariance(final Date optionDate, final Period swapTenor, final double strike,
            final boolean extrapolate) {
        final double v = volatility(optionDate, swapTenor, strike, extrapolate);
        return v * v * timeFromReference(optionDate);
    }

    /** The Black variance for a given option date and swap length, which must be in range. */
    public double blackVariance(final Date optionDate, final double swapLength, final double strike) {
        return blackVariance(optionDate, swapLength, strike, false);
    }

    public double blackVariance(final Date optionDate, final double swapLength, final double strike,
            final boolean extrapolate) {
        final double v = volatility(optionDate, swapLength, strike, extrapolate);
        return v * v * timeFromReference(optionDate);
    }

    /** The Black variance for a given option time and swap tenor, which must be in range. */
    public double blackVariance(final double optionTime, final Period swapTenor, final double strike) {
        return blackVariance(optionTime, swapTenor, strike, false);
    }

    public double blackVariance(final double optionTime, final Period swapTenor, final double strike,
            final boolean extrapolate) {
        final double v = volatility(optionTime, swapTenor, strike, extrapolate);
        return v * v * optionTime;
    }

    /** The Black variance for a given option time and swap length, which must be in range. */
    public double blackVariance(final double optionTime, final double swapLength, final double strike) {
        return blackVariance(optionTime, swapLength, strike, false);
    }

    public double blackVariance(final double optionTime, final double swapLength, final double strike,
            final boolean extrapolate) {
        final double v = volatility(optionTime, swapLength, strike, extrapolate);
        return v * v * optionTime;
    }

    //
    // shift of a shifted lognormal volatility
    //

    /** The shift for a given option tenor and swap tenor, which must be in range. */
    public double shift(final Period optionTenor, final Period swapTenor) {
        return shift(optionTenor, swapTenor, false);
    }

    public double shift(final Period optionTenor, final Period swapTenor, final boolean extrapolate) {
        return shift(optionDateFromTenor(optionTenor), swapTenor, extrapolate);
    }

    /** The shift for a given option tenor and swap length, which must be in range. */
    public double shift(final Period optionTenor, final double swapLength) {
        return shift(optionTenor, swapLength, false);
    }

    public double shift(final Period optionTenor, final double swapLength, final boolean extrapolate) {
        return shift(optionDateFromTenor(optionTenor), swapLength, extrapolate);
    }

    /** The shift for a given option date and swap tenor, which must be in range. */
    public double shift(final Date optionDate, final Period swapTenor) {
        return shift(optionDate, swapTenor, false);
    }

    public double shift(final Date optionDate, final Period swapTenor, final boolean extrapolate) {
        checkSwapTenor(swapTenor, extrapolate);
        checkRange(optionDate, extrapolate);
        return shiftImpl(optionDate, swapTenor);
    }

    /** The shift for a given option date and swap length, which must be in range. */
    public double shift(final Date optionDate, final double swapLength) {
        return shift(optionDate, swapLength, false);
    }

    public double shift(final Date optionDate, final double swapLength, final boolean extrapolate) {
        checkSwapTenor(swapLength, extrapolate);
        checkRange(optionDate, extrapolate);
        return shiftImpl(timeFromReference(optionDate), swapLength);
    }

    /** The shift for a given option time and swap tenor, which must be in range. */
    public double shift(final double optionTime, final Period swapTenor) {
        return shift(optionTime, swapTenor, false);
    }

    public double shift(final double optionTime, final Period swapTenor, final boolean extrapolate) {
        checkSwapTenor(swapTenor, extrapolate);
        checkRange(optionTime, extrapolate);
        return shiftImpl(optionTime, swapLength(swapTenor));
    }

    /** The shift for a given option time and swap length, which must be in range. */
    public double shift(final double optionTime, final double swapLength) {
        return shift(optionTime, swapLength, false);
    }

    public double shift(final double optionTime, final double swapLength, final boolean extrapolate) {
        checkSwapTenor(swapLength, extrapolate);
        checkRange(optionTime, extrapolate);
        return shiftImpl(optionTime, swapLength);
    }

    //
    // smile
    //

    /** The smile for a given option tenor and swap tenor, which must be in range. */
    public SmileSection smileSection(final Period optionTenor, final Period swapTenor) {
        return smileSection(optionTenor, swapTenor, false);
    }

    public SmileSection smileSection(final Period optionTenor, final Period swapTenor, final boolean extrapolate) {
        return smileSection(optionDateFromTenor(optionTenor), swapTenor, extrapolate);
    }

    /** The smile for a given option tenor and swap length, which must be in range. */
    public SmileSection smileSection(final Period optionTenor, final double swapLength) {
        return smileSection(optionTenor, swapLength, false);
    }

    public SmileSection smileSection(final Period optionTenor, final double swapLength, final boolean extrapolate) {
        checkSwapTenor(swapLength, extrapolate);
        final Date optionDate = optionDateFromTenor(optionTenor);
        checkRange(optionDate, extrapolate);
        return smileSection(optionDate, swapLength); // C++ forgets the extrapolation here
    }

    /** The smile for a given option date and swap tenor, which must be in range. */
    public SmileSection smileSection(final Date optionDate, final Period swapTenor) {
        return smileSection(optionDate, swapTenor, false);
    }

    public SmileSection smileSection(final Date optionDate, final Period swapTenor, final boolean extrapolate) {
        checkSwapTenor(swapTenor, extrapolate);
        checkRange(optionDate, extrapolate);
        return smileSectionImpl(optionDate, swapTenor);
    }

    /** The smile for a given option date and swap length, which must be in range. */
    public SmileSection smileSection(final Date optionDate, final double swapLength) {
        return smileSection(optionDate, swapLength, false);
    }

    public SmileSection smileSection(final Date optionDate, final double swapLength, final boolean extrapolate) {
        checkSwapTenor(swapLength, extrapolate);
        checkRange(optionDate, extrapolate);
        return smileSection(timeFromReference(optionDate), swapLength); // as above
    }

    /** The smile for a given option time and swap tenor, which must be in range. */
    public SmileSection smileSection(final double optionTime, final Period swapTenor) {
        return smileSection(optionTime, swapTenor, false);
    }

    public SmileSection smileSection(final double optionTime, final Period swapTenor, final boolean extrapolate) {
        checkSwapTenor(swapTenor, extrapolate);
        checkRange(optionTime, extrapolate);
        return smileSection(optionTime, swapLength(swapTenor)); // as above
    }

    /** The smile for a given option time and swap length, which must be in range. */
    public SmileSection smileSection(final double optionTime, final double swapLength) {
        return smileSection(optionTime, swapLength, false);
    }

    public SmileSection smileSection(final double optionTime, final double swapLength, final boolean extrapolate) {
        checkSwapTenor(swapLength, extrapolate);
        checkRange(optionTime, extrapolate);
        return smileSectionImpl(optionTime, swapLength);
    }

    //
    // limits
    //

    /** The largest swap tenor for which the term structure can return volatilities. */
    public abstract Period maxSwapTenor();

    /** The largest swap length for which the term structure can return volatilities. */
    public double maxSwapLength() {
        return swapLength(maxSwapTenor());
    }

    public VolatilityType volatilityType() {
        return VolatilityType.ShiftedLognormal;
    }

    /** The length in years of a swap tenor, which does not depend on the day counter. */
    public double swapLength(final Period p) {
        if (p.length() <= 0) {
            throw new LibraryException("non-positive swap tenor (" + p.getShortFormat() + ") given");
        }
        return switch (p.units()) {
            case Months -> p.length() / 12.0;
            case Years -> p.length();
            default -> throw new LibraryException("invalid Time Unit (" + p.units() + ") for swap length");
        };
    }

    /** The length in years of a swap between two dates, rounded to whole months. */
    public double swapLength(final Date start, final Date end) {
        QL.require(end.gt(start), "swap end date (" + end + ") must be greater than start (" + start + ")");
        double result = (end.sub(start)) / 365.25 * 12.0; // month unit
        result = new Rounding(0).operator(result);
        result /= 12.0;
        return result;
    }

    //
    // implementation
    //

    protected SmileSection smileSectionImpl(final Date optionDate, final Period swapTenor) {
        return smileSectionImpl(timeFromReference(optionDate), swapLength(swapTenor));
    }

    protected abstract SmileSection smileSectionImpl(double optionTime, double swapLength);

    protected double volatilityImpl(final Date optionDate, final Period swapTenor, final double strike) {
        return volatilityImpl(timeFromReference(optionDate), swapLength(swapTenor), strike);
    }

    protected abstract double volatilityImpl(double optionTime, double swapLength, double strike);

    protected double shiftImpl(final Date optionDate, final Period swapTenor) {
        return shiftImpl(timeFromReference(optionDate), swapLength(swapTenor));
    }

    protected double shiftImpl(final double optionTime, final double swapLength) {
        QL.require(volatilityType() == VolatilityType.ShiftedLognormal,
                "shift parameter only makes sense for lognormal volatilities");
        return 0.0;
    }

    protected void checkSwapTenor(final Period swapTenor, final boolean extrapolate) {
        if (swapTenor.length() <= 0) {
            throw new LibraryException("non-positive swap tenor (" + swapTenor.getShortFormat() + ") given");
        }
        if (!(extrapolate || allowsExtrapolation() || swapTenor.le(maxSwapTenor()))) {
            throw new LibraryException("swap tenor (" + swapTenor.getShortFormat() + ") is past max tenor ("
                    + maxSwapTenor().getShortFormat() + ")");
        }
    }

    protected void checkSwapTenor(final double swapLength, final boolean extrapolate) {
        if (!(swapLength > 0.0)) {
            throw new LibraryException("non-positive swap length (" + number(swapLength) + ") given");
        }
        if (!(extrapolate || allowsExtrapolation() || swapLength <= maxSwapLength())) {
            throw new LibraryException("swap tenor (" + number(swapLength) + ") is past max tenor ("
                    + number(maxSwapLength()) + ")");
        }
    }
}
