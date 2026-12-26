/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
 */
/*
 Copyright (C) 2007 Ferdinando Ametrano
 Copyright (C) 2007 Giorgio Facchinetti
 Copyright (C) 2015 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.termstructures.volatilities.optionlet;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.CompoundingOvernightIndexedCouponPricer;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.capfloor.BachelierCapFloorEngine;
import org.jquantlib.pricingengines.capfloor.BlackCapFloorEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.capfloor.CapFloorTermVolSurface;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;

import java.util.ArrayList;
import java.util.List;

/**
 * {@link StrippedOptionletBase} specialization. Concrete subclasses implement {@link #performCalculations()} to
 * populate the optionlet vols matrix.
 * <p>
 * The caps of an Ibor index start at the spot date and leave out the first optionlet, whose rate is already set. Those
 * of an overnight index start at the reference date of the surface and have one optionlet for each compounded coupon,
 * the first one included.
 *
 * <p>Port of C++ QuantLib v1.44.1
 * {@code ql/termstructures/volatility/optionlet/optionletstripper.{hpp,cpp}}.
 *
 * <h3>Java port deviations from C++ v1.44.1</h3>
 * <ul>
 *  <li>{@code ext::optional<Period>} → nullable {@link Period} reference;
 *      Java's {@code null} is the optional-empty equivalent.</li>
 *  <li>The protected mutable state (optionlet dates / times / strikes /
 *      vols / atm rates / payment dates / accrual periods) follows the C++
 *      member layout to enable subclass implementations to populate it
 *      directly.</li>
 * </ul>
 */
public abstract class OptionletStripper extends StrippedOptionletBase {

    //
    // protected state — accessible by subclasses (mirrors C++ protected members)
    //

    protected final CapFloorTermVolSurface termVolSurface_;
    protected final IborIndex iborIndex_;
    protected final Handle< YieldTermStructure > discount_;
    protected final int nStrikes_;
    protected final List< List< Double > > optionletStrikes_;
    protected final List< List< Double > > optionletVolatilities_;
    protected final List< Double > optionletTimes_;
    protected final List< Date > optionletDates_;
    protected final List< Period > optionletTenors_;
    protected final List< Double > atmOptionletRate_;
    protected final List< Date > optionletPaymentDates_;
    protected final List< Double > optionletAccrualPeriods_;
    protected final List< Period > capFloorLengths_;
    protected final VolatilityType volatilityType_;
    protected final double displacement_;
    /** Nullable; mirrors C++ {@code ext::optional<Period>}. */
    protected final Period optionletFrequency_;
    protected final int paymentLag_;
    private final boolean isOvernightIndex_;
    protected int nOptionletTenors_;

    //
    // protected constructor
    //

    /** Pays at the end of each accrual period. */
    protected OptionletStripper(final CapFloorTermVolSurface termVolSurface, final IborIndex iborIndex,
            final Handle< YieldTermStructure > discount, final VolatilityType type, final double displacement,
            final Period optionletFrequency) {
        this(termVolSurface, iborIndex, discount, type, displacement, optionletFrequency, 0);
    }

    /**
     * @param termVolSurface     required (non-null)
     * @param iborIndex          required (non-null)
     * @param discount           optional discount curve handle; pass empty handle to fall back to iborIndex forwarding
     *                           curve
     * @param type               volatility type (ShiftedLognormal or Normal)
     * @param displacement       strike displacement (zero for Normal)
     * @param optionletFrequency nullable; required when iborIndex is an {@link OvernightIndex}
     * @param paymentLag         business days between the end of an accrual period and its payment
     */
    protected OptionletStripper(final CapFloorTermVolSurface termVolSurface, final IborIndex iborIndex,
            final Handle< YieldTermStructure > discount, final VolatilityType type, final double displacement,
            final Period optionletFrequency, final int paymentLag) {
        this.termVolSurface_ = termVolSurface;
        this.iborIndex_ = iborIndex;
        this.discount_ = discount;
        this.nStrikes_ = termVolSurface.strikes().length;
        this.volatilityType_ = type;
        this.displacement_ = displacement;
        this.optionletFrequency_ = optionletFrequency;
        this.paymentLag_ = paymentLag;
        this.isOvernightIndex_ = iborIndex instanceof OvernightIndex;

        if ( volatilityType_ == VolatilityType.Normal ) {
            QL.require(displacement_ == 0.0, "non-null displacement is not allowed with Normal model");
        }
        if ( isOvernightIndex_ ) {
            QL.require(optionletFrequency_ != null, "an optionlet frequency is required when using an overnight index");
        }

        termVolSurface.addObserver(this);
        iborIndex.addObserver(this);
        if ( discount != null ) {
            discount.addObserver(this);
        }
        new Settings().evaluationDate().addObserver(this);

        final Period indexTenor = (optionletFrequency_ != null) ? optionletFrequency_ : iborIndex_.tenor();
        final List< Period > termTenors = termVolSurface.optionTenors();
        final Period maxCapFloorTenor = termTenors.get(termTenors.size() - 1);

        this.optionletTenors_ = new ArrayList<>();
        this.capFloorLengths_ = new ArrayList<>();
        // an optionlet starts where its cap ends for an overnight index, and one period before for the others
        Period optionletTenor = indexTenor;
        Period capFloorLength = isOvernightIndex_ ? indexTenor : indexTenor.add(indexTenor);
        QL.require(maxCapFloorTenor.ge(capFloorLength),
                "too short (" + maxCapFloorTenor + ") capfloor term vol termVolSurface");
        while ( capFloorLength.le(maxCapFloorTenor) ) {
            optionletTenors_.add(optionletTenor);
            capFloorLengths_.add(capFloorLength);
            optionletTenor = optionletTenor.add(indexTenor);
            capFloorLength = capFloorLength.add(indexTenor);
        }
        this.nOptionletTenors_ = optionletTenors_.size();

        this.optionletVolatilities_ = new ArrayList<>(nOptionletTenors_);
        this.optionletStrikes_ = new ArrayList<>(nOptionletTenors_);
        final double[] surfStrikes = termVolSurface.strikes();
        for ( int i = 0; i < nOptionletTenors_; ++i ) {
            final List< Double > volRow = new ArrayList<>(nStrikes_);
            final List< Double > strikeRow = new ArrayList<>(nStrikes_);
            for ( int j = 0; j < nStrikes_; ++j ) {
                volRow.add(0.0);
                strikeRow.add(surfStrikes[j]);
            }
            optionletVolatilities_.add(volRow);
            optionletStrikes_.add(strikeRow);
        }
        this.optionletDates_ = newFilledList(nOptionletTenors_, null);
        this.optionletTimes_ = newFilledList(nOptionletTenors_, 0.0);
        this.atmOptionletRate_ = newFilledList(nOptionletTenors_, 0.0);
        this.optionletPaymentDates_ = newFilledList(nOptionletTenors_, null);
        this.optionletAccrualPeriods_ = newFilledList(nOptionletTenors_, 0.0);
    }

    //
    // StrippedOptionletBase interface
    //

    private static < T > List< T > newFilledList(final int n, final T initial) {
        final List< T > out = new ArrayList<>(n);
        for ( int i = 0; i < n; ++i ) {
            out.add(initial);
        }
        return out;
    }

    @Override
    public List< Double > optionletStrikes(final int i) {
        calculate();
        QL.require(i < optionletStrikes_.size(),
                "index (" + i + ") must be less than optionletStrikes size (" + optionletStrikes_.size() + ")");
        return optionletStrikes_.get(i);
    }

    @Override
    public List< Double > optionletVolatilities(final int i) {
        calculate();
        QL.require(i < optionletVolatilities_.size(),
                "index (" + i + ") must be less than optionletVolatilities size (" + optionletVolatilities_.size()
                        + ")");
        return optionletVolatilities_.get(i);
    }

    public List< Period > optionletFixingTenors() {
        return optionletTenors_;
    }

    @Override
    public List< Date > optionletFixingDates() {
        calculate();
        return Dates.copy(optionletDates_);
    }

    @Override
    public List< Double > optionletFixingTimes() {
        calculate();
        return optionletTimes_;
    }

    @Override
    public int optionletMaturities() {
        return optionletTenors_.size();
    }

    public List< Date > optionletPaymentDates() {
        calculate();
        return Dates.copy(optionletPaymentDates_);
    }

    public List< Double > optionletAccrualPeriods() {
        calculate();
        return optionletAccrualPeriods_;
    }

    @Override
    public List< Double > atmOptionletRates() {
        calculate();
        return atmOptionletRate_;
    }

    @Override
    public DayCounter dayCounter() {
        return termVolSurface_.dayCounter();
    }

    @Override
    public Calendar calendar() {
        return termVolSurface_.calendar();
    }

    @Override
    public int settlementDays() {
        return termVolSurface_.settlementDays();
    }

    @Override
    public BusinessDayConvention businessDayConvention() {
        return termVolSurface_.businessDayConvention();
    }

    public CapFloorTermVolSurface termVolSurface() {
        return termVolSurface_;
    }

    public IborIndex iborIndex() {
        return iborIndex_;
    }

    @Override
    public double displacement() {
        return displacement_;
    }

    @Override
    public VolatilityType volatilityType() {
        return volatilityType_;
    }

    //
    // helpers
    //

    /** Nullable: returns the optionlet frequency (or {@code null} if unset). */
    public Period optionletFrequency() {
        return optionletFrequency_;
    }

    public int paymentLag() {
        return paymentLag_;
    }

    protected final boolean isOvernightIndex() {
        return isOvernightIndex_;
    }

    /** The coupons that have an optionlet in a cap or floor of this length. */
    protected final Leg makeCapFloorLeg(final Period capFloorLength) {
        if ( iborIndex_ instanceof final OvernightIndex overnightIndex ) {
            final Calendar calendar = termVolSurface_.calendar();
            final BusinessDayConvention convention = termVolSurface_.businessDayConvention();
            final Date startDate = termVolSurface_.referenceDate().clone();
            final Date endDate = calendar.advance(startDate, capFloorLength, convention);
            final Schedule schedule = new Schedule(startDate, endDate, optionletFrequency_, calendar, convention,
                    convention, DateGeneration.Rule.Forward, false);
            return new OvernightLeg(schedule, overnightIndex)
                    .withNotionals(1.0)
                    .withPaymentCalendar(calendar)
                    .withPaymentAdjustment(convention)
                    .withPaymentLag(paymentLag_)
                    .withCouponPricer(new CompoundingOvernightIndexedCouponPricer())
                    .leg();
        }

        final Calendar calendar = iborIndex_.fixingCalendar();
        final BusinessDayConvention convention = iborIndex_.businessDayConvention();
        final Date startDate = iborIndex_.valueDate(calendar.adjust(new Settings().evaluationDate()));
        final Schedule schedule = new Schedule(startDate, startDate.add(capFloorLength), iborIndex_.tenor(), calendar,
                convention, convention, DateGeneration.Rule.Backward, false);
        final Leg leg = new IborLeg(schedule, iborIndex_)
                .withNotionals(1.0)
                .withPaymentDayCounter(iborIndex_.dayCounter())
                .withPaymentAdjustment(convention)
                .withPaymentLag(paymentLag_)
                .Leg();
        leg.remove(0); // its rate is already set
        if ( leg.isEmpty() ) {
            throw new LibraryException("cap/floor length " + capFloorLength + " does not contain any optionlets");
        }
        return leg;
    }

    protected final Handle< OptionletVolatilityStructure > constantOptionletVolatility(
            final Handle< Quote > volatility) {
        return new Handle<>(new ConstantOptionletVolatility(termVolSurface_.referenceDate(),
                termVolSurface_.calendar(), termVolSurface_.businessDayConvention(), volatility,
                termVolSurface_.dayCounter(), volatilityType_, displacement_));
    }

    /**
     * An engine with one volatility. Its time starts at the reference date of the surface for an overnight index, and
     * at the evaluation date for the others.
     */
    protected final PricingEngine makeCapFloorQuoteEngine(final Handle< YieldTermStructure > discountCurve,
            final Handle< Quote > volatility) {
        if ( isOvernightIndex_ ) {
            return makeCapFloorPricingEngine(discountCurve, constantOptionletVolatility(volatility));
        }
        return switch ( volatilityType_ ) {
            case ShiftedLognormal ->
                    new BlackCapFloorEngine(discountCurve, volatility, termVolSurface_.dayCounter(), displacement_);
            case Normal -> new BachelierCapFloorEngine(discountCurve, volatility, termVolSurface_.dayCounter());
        };
    }

    protected final PricingEngine makeCapFloorPricingEngine(final Handle< YieldTermStructure > discountCurve,
            final Handle< OptionletVolatilityStructure > volatility) {
        return switch ( volatilityType_ ) {
            case ShiftedLognormal -> new BlackCapFloorEngine(discountCurve, volatility, displacement_);
            case Normal -> new BachelierCapFloorEngine(discountCurve, volatility);
        };
    }
}
