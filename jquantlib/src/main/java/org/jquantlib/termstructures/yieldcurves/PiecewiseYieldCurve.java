/*
 Copyright (C) 2008 Richard Gomes

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2005, 2006, 2007 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.termstructures.yieldcurves;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.Interpolation.Interpolator;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.AbstractYieldTermStructure;
import org.jquantlib.termstructures.*;
import org.jquantlib.time.*;
import org.jquantlib.util.LazyObject;
import org.jquantlib.util.Observer;
import org.jquantlib.util.Pair;

import java.util.List;

/**
 * Piecewise yield term structure
 * <p>
 * This term structure is bootstrapped on a number of interest rate instruments which are passed as a vector of handles
 * to RateHelper instances. Their maturities mark the boundaries of the interpolated segments.
 * <p>
 * Each segment is determined sequentially starting from the earliest period to the latest and is chosen so that the
 * instrument whose maturity marks the end of such segment is correctly repriced on the curve.
 *
 * @author Richard Gomes
 * @note The bootstrapping algorithm will raise an exception if any two instruments have the same maturity date.
 * @category yieldtermstructures
 */
@SuppressWarnings({"unchecked","deprecation"})
public class PiecewiseYieldCurve< T extends Traits, I extends Interpolator, B extends Bootstrap > extends LazyObject
        implements PiecewiseCurve< I >, MultiCurveBootstrapProvider, Observer.WithSources {

    private final Observer.Sources sources = new Observer.Sources();

    @Override
    public final Observer.Sources sources() {
        return sources;
    }

    //=============================================================================================
    //                                      Translation Notes                                    //
    //                                                                                           //
    // We are purposely diverging from QuantLib in regards to usage of std::vector.              //
    //                                                                                           //
    // The normal way of translating std::vector<T> would be employing List<T> but, in the       //
    // specific case of PiecewiseYieldCurve, it would impose more complexity and would require   //
    // data transformations which would directly impact performance. On the other hand, benefits //
    // provided by Lists are not necessary here because only indexed access is required, nothing //
    // else.                                                                                     //
    //                                                                                           //
    // Richard Gomes 14-FEB-2011                                                                 // 
    //=============================================================================================

    //
    // private final fields
    //

    private final Class< T > classT;
    private final Class< I > classI;
    private final Class< B > classB;
    private final Traits.Curve baseCurve;
    /**
     * For spread-curve traits ({@link SpreadBootstrapTraits}) this is the handle of the underlying base yield curve
     * carried through to {@link InterpolatedSpreadDiscountCurve}. {@code null} for ordinary traits
     * (Discount / ZeroYield / ForwardRate / SimpleZeroYield).
     */
    private final Handle< YieldTermStructure > spreadBaseCurve;

    private final RateHelper[] instruments;
    private final double accuracy;
    //
    // package private fields
    //
    private final Traits traits;
    private final Interpolator interpolator;
    private final Bootstrap bootstrap;
    /** Whether the reference date follows the evaluation date, as {@code TermStructure::moving_} in C++. */
    private final boolean moving;

    // *********************************************************
    // * Case 1 : initByReference with Formal Class Parameters *
    // *********************************************************

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final Date referenceDate, final RateHelper[] instruments, final DayCounter dayCounter) {
        this(classT, classI, classB, referenceDate, instruments, dayCounter, new Handle/*<Quote>*/[0], new Date[0],
                1.0e-12, constructInterpolator(classI),
                null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final Date referenceDate, final RateHelper[] instruments, final DayCounter dayCounter,
            //----
            final Handle< Quote >[] jumps) {
        this(classT, classI, classB, referenceDate, instruments, dayCounter, jumps, new Date[0], 1.0e-12,
                constructInterpolator(classI),
                null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final Date referenceDate, final RateHelper[] instruments, final DayCounter dayCounter,
            //----
            final Handle< Quote >[] jumps, final Date[] jumpDates) {
        this(classT, classI, classB, referenceDate, instruments, dayCounter, jumps, jumpDates, 1.0e-12,
                constructInterpolator(classI),
                null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final Date referenceDate, final RateHelper[] instruments, final DayCounter dayCounter,
            //----
            final Handle< Quote >[] jumps, final Date[] jumpDates, final /*@Real*/ double accuracy) {
        this(classT, classI, classB, referenceDate, instruments, dayCounter, jumps, jumpDates, accuracy,
                constructInterpolator(classI),
                null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final Date referenceDate, final RateHelper[] instruments, final DayCounter dayCounter,
            //----
            final Handle< Quote >[] jumps, final Date[] jumpDates, final /*@Real*/ double accuracy,
            final Interpolator interpolator) {
        this(classT, classI, classB, referenceDate, instruments, dayCounter, jumps, jumpDates, accuracy, interpolator,
                null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final Date referenceDate, final RateHelper[] instruments, final DayCounter dayCounter,
            //----
            final Handle< Quote >[] jumps, final Date[] jumpDates, final /*@Real*/ double accuracy,
            final Interpolator interpolator, final Bootstrap bootstrap) {

        QL.require(classT != null, "Generic type for Traits is null");
        QL.require(classI != null, "Generic type for Interpolation is null");
        QL.require(classB != null, "Generic type for Bootstrap is null");
        this.classT = classT;
        this.classI = classI;
        this.classB = classB;

        this.interpolator = interpolator == null ? constructInterpolator(classI) : interpolator;
        this.bootstrap = bootstrap == null ? constructBootstrap(classB) : bootstrap.copy();


        // instantiate base class and call super constructor
        this.spreadBaseCurve = null;
        this.baseCurve = constructBaseClass(classT, classI, null, referenceDate, dayCounter, jumps, jumpDates,
                this.interpolator);
        this.moving = false;
        this.instruments = instruments;

        this.accuracy = accuracy;
        this.traits = constructTraits(classT);

        if ( jumps != null ) {
            for ( final Handle< Quote > jump : jumps ) {
                jump.addObserver(this);
            }
        }
        this.bootstrap.setup(this);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            final Date referenceDate, final RateHelper[] instruments, final DayCounter dayCounter,
            final Interpolator interpolator) {
        this(classT, classI, classB, referenceDate, instruments, dayCounter, interpolator, null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            final Date referenceDate, final RateHelper[] instruments, final DayCounter dayCounter,
            final Bootstrap bootstrap) {
        this(classT, classI, classB, referenceDate, instruments, dayCounter, null, bootstrap);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            final Date referenceDate, final RateHelper[] instruments, final DayCounter dayCounter,
            final Interpolator interpolator, final Bootstrap bootstrap) {
        this(classT, classI, classB, referenceDate, instruments, dayCounter,
                new Handle/*<Quote>*/[0], new Date[0], 1.0e-12, interpolator, bootstrap);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            final /*@Natural*/ int settlementDays, final Calendar calendar, final RateHelper[] instruments,
            final DayCounter dayCounter,
            final Interpolator interpolator) {
        this(classT, classI, classB, settlementDays, calendar, instruments, dayCounter, interpolator, null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            final /*@Natural*/ int settlementDays, final Calendar calendar, final RateHelper[] instruments,
            final DayCounter dayCounter,
            final Bootstrap bootstrap) {
        this(classT, classI, classB, settlementDays, calendar, instruments, dayCounter, null, bootstrap);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            final /*@Natural*/ int settlementDays, final Calendar calendar, final RateHelper[] instruments,
            final DayCounter dayCounter,
            final Interpolator interpolator, final Bootstrap bootstrap) {
        this(classT, classI, classB, settlementDays, calendar, instruments, dayCounter,
                new Handle/*<Quote>*/[0], new Date[0], 1.0e-12, interpolator, bootstrap);
    }

    // ************************************************************
    // * Case 3 : initBySpreadBaseCurve — spread curves on top of *
    // *           a base YieldTermStructure (SpreadBootstrapTraits)*
    // ************************************************************

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final Handle< YieldTermStructure > spreadBaseCurve, final RateHelper[] instruments,
            //----
            final Interpolator interpolator) {
        this(classT, classI, classB, spreadBaseCurve, instruments, 1.0e-12, interpolator,
                null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final Handle< YieldTermStructure > spreadBaseCurve, final RateHelper[] instruments,
            //----
            final /*@Real*/ double accuracy, final Interpolator interpolator, final Bootstrap bootstrap) {

        QL.require(classT != null, "Generic type for Traits is null");
        QL.require(classI != null, "Generic type for Interpolation is null");
        QL.require(classB != null, "Generic type for Bootstrap is null");
        QL.require(spreadBaseCurve != null, "base curve handle must not be null");
        this.classT = classT;
        this.classI = classI;
        this.classB = classB;

        this.interpolator = interpolator == null ? constructInterpolator(classI) : interpolator;
        this.bootstrap = bootstrap == null ? constructBootstrap(classB) : bootstrap.copy();

        // Build the (spread) base curve using the supplied baseCurve handle. The day counter and reference
        // date are sourced from the base curve at query time (see InterpolatedSpreadDiscountCurve).
        this.spreadBaseCurve = spreadBaseCurve;
        this.baseCurve = constructBaseClass(classT, classI, spreadBaseCurve, null, null, null, null,
                this.interpolator);
        // In C++ this is one object, and its update() is that of the bootstrapped curve.
        spreadBaseCurve.deleteObserver(this.baseCurve);
        spreadBaseCurve.addObserver(this);
        this.moving = false;
        this.instruments = instruments;

        this.accuracy = accuracy;
        this.traits = constructTraits(classT);

        this.bootstrap.setup(this);
    }

    // ********************************************************
    // * Case 2 : initByCalendar with Formal Class Parameters *
    // ********************************************************

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final /*@Natural*/ int settlementDays, final Calendar calendar, final RateHelper[] instruments,
            final DayCounter dayCounter) {
        this(classT, classI, classB, settlementDays, calendar, instruments, dayCounter, new Handle /*<Quote>*/ [0],
                new Date[0], 1.0e-12, constructInterpolator(classI),
                null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final /*@Natural*/ int settlementDays, final Calendar calendar, final RateHelper[] instruments,
            final DayCounter dayCounter,
            //----
            final Handle< Quote >[] jumps) {
        this(classT, classI, classB, settlementDays, calendar, instruments, dayCounter, jumps, new Date[0], 1.0e-12,
                constructInterpolator(classI),
                null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final /*@Natural*/ int settlementDays, final Calendar calendar, final RateHelper[] instruments,
            final DayCounter dayCounter,
            //----
            final Handle< Quote >[] jumps, final Date[] jumpDates) {
        this(classT, classI, classB, settlementDays, calendar, instruments, dayCounter, jumps, jumpDates, 1.0e-12,
                constructInterpolator(classI),
                null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final /*@Natural*/ int settlementDays, final Calendar calendar, final RateHelper[] instruments,
            final DayCounter dayCounter,
            //----
            final Handle< Quote >[] jumps, final Date[] jumpDates, final /*@Real*/ double accuracy) {
        this(classT, classI, classB, settlementDays, calendar, instruments, dayCounter, jumps, jumpDates, accuracy,
                constructInterpolator(classI),
                null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final /*@Natural*/ int settlementDays, final Calendar calendar, final RateHelper[] instruments,
            final DayCounter dayCounter,
            //----
            final Handle< Quote >[] jumps, final Date[] jumpDates, final /*@Real*/ double accuracy,
            final Interpolator interpolator) {
        this(classT, classI, classB, settlementDays, calendar, instruments, dayCounter, jumps, jumpDates, accuracy,
                interpolator, null);
    }

    public PiecewiseYieldCurve(final Class< T > classT, final Class< I > classI, final Class< B > classB,
            //--
            final /*@Natural*/ int settlementDays, final Calendar calendar, final RateHelper[] instruments,
            final DayCounter dayCounter,
            //----
            final Handle< Quote >[] jumps, final Date[] jumpDates, final /*@Real*/ double accuracy,
            final Interpolator interpolator, final Bootstrap bootstrap) {

        QL.require(classT != null, "Generic type for Traits is null");
        QL.require(classI != null, "Generic type for Interpolation is null");
        QL.require(classB != null, "Generic type for Bootstrap is null");
        this.classT = classT;
        this.classI = classI;
        this.classB = classB;

        this.interpolator = interpolator == null ? constructInterpolator(classI) : interpolator;
        this.bootstrap = bootstrap == null ? constructBootstrap(classB) : bootstrap.copy();


        // instantiate base class and call super constructor
        this.spreadBaseCurve = null;
        this.baseCurve = constructBaseClass(classT, classI, settlementDays, calendar, dayCounter, jumps, jumpDates,
                this.interpolator);
        ((AbstractYieldTermStructure) this.baseCurve).fixJumpTimes();
        this.moving = true;
        this.instruments = instruments;

        this.accuracy = accuracy;
        this.traits = constructTraits(classT);

        if ( jumps != null ) {
            for ( final Handle< Quote > jump : jumps ) {
                jump.addObserver(this);
            }
        }
        this.bootstrap.setup(this);
        // The base curve tracks the reference date. The lazy bootstrap must also be invalidated
        // when none of the helpers moves (termstructure.cpp:34-36, piecewiseyieldcurve.hpp:220-229).
        new Settings().evaluationDate().addObserver(this);
    }

    static private Traits.Curve constructBaseClass(final Class< ? > classT, final Class< ? > classI,
            final Handle< YieldTermStructure > spreadBaseCurve,
            final Date referenceDate, final DayCounter dayCounter, final Handle< Quote >[] jumps, final Date[] jumpDates,
            final Interpolator interpolator) {
        if ( classT == SpreadBootstrapTraits.class ) {
            QL.require(spreadBaseCurve != null, "SpreadBootstrapTraits requires a base-curve handle");
            return new InterpolatedSpreadDiscountCurve(classI, spreadBaseCurve, interpolator);
        } else if ( classT == Discount.class )
            return new InterpolatedDiscountCurve(classI, referenceDate, dayCounter, jumps, jumpDates, interpolator);
        else if ( classT == ForwardRate.class )
            return new InterpolatedForwardCurve(classI, referenceDate, dayCounter, jumps, jumpDates, interpolator);
        else if ( classT == ZeroYield.class )
            return new InterpolatedZeroCurve(classI, referenceDate, dayCounter, jumps, jumpDates, interpolator);
        else if ( classT == SimpleZeroYield.class )
            return new InterpolatedSimpleZeroCurve(classI, referenceDate, dayCounter, jumps, jumpDates, interpolator);
        else
            throw new LibraryException(
                    "only Discount, ForwardRate, ZeroYield, SimpleZeroYield and SpreadBootstrapTraits are supported");
    }

    static private Traits.Curve constructBaseClass(final Class< ? > classT, final Class< ? > classI,
            final /*@Natural*/ int settlementDays, final Calendar calendar, final DayCounter dayCounter,
            final Handle< Quote >[] jumps, final Date[] jumpDates, final Interpolator interpolator) {
        if ( classT == Discount.class )
            return new InterpolatedDiscountCurve(classI, settlementDays, calendar, dayCounter, jumps, jumpDates,
                    interpolator);
        else if ( classT == ForwardRate.class )
            return new InterpolatedForwardCurve(classI, settlementDays, calendar, dayCounter, jumps, jumpDates,
                    interpolator);
        else if ( classT == ZeroYield.class )
            return new InterpolatedZeroCurve(classI, settlementDays, calendar, dayCounter, jumps, jumpDates,
                    interpolator);
        else if ( classT == SimpleZeroYield.class )
            return new InterpolatedSimpleZeroCurve(classI, settlementDays, calendar, dayCounter, jumps, jumpDates,
                    interpolator);
        else if ( classT == SpreadBootstrapTraits.class )
            throw new LibraryException(
                    "SpreadBootstrapTraits cannot be constructed with settlementDays — use the Handle<YieldTermStructure> base-curve constructor");
        else
            throw new LibraryException(
                    "only Discount, ForwardRate, ZeroYield, SimpleZeroYield and SpreadBootstrapTraits are supported");
    }

    static private Traits constructTraits(final Class< ? > classT) {
        if ( Traits.class.isAssignableFrom(classT) ) {
            try {
                return (Traits) classT.newInstance();
            } catch ( final Exception e ) {
                throw new LibraryException("could not instantiate Traits", e);
            }
        }

        throw new LibraryException("not a Traits");
    }

    static private Interpolator constructInterpolator(final Class< ? > classI) {
        if ( Interpolator.class.isAssignableFrom(classI) ) {
            try {
                return (Interpolator) classI.newInstance();
            } catch ( final Exception e ) {
                throw new LibraryException("could not instantiate Interpolator", e);
            }
        }

        throw new LibraryException("not an Interpolator");
    }

    static private Bootstrap constructBootstrap(final Class< ? > classB) {
        if ( Bootstrap.class.isAssignableFrom(classB) ) {
            try {
                return (Bootstrap) classB.getConstructor().newInstance();
            } catch ( final Exception e ) {
                throw new LibraryException("could not instantiate Bootstrap", e);
            }
        }

        throw new LibraryException("not a Bootstrap");
    }

    //
    // protected accessors (subclass-only)
    //

    /**
     * Expose the underlying {@link Traits.Curve} so {@link PiecewiseSpreadYieldCurve} can downcast to
     * {@link InterpolatedSpreadDiscountCurve} and retrieve its {@code baseCurve()} handle. This mirrors the C++
     * dispatch where {@code PiecewiseSpreadYieldCurve} inherits the inner base-curve API.
     */
    protected Traits.Curve baseTraitsCurve() {
        return baseCurve;
    }

    /**
     * Returns the spread base-curve handle iff this curve was constructed with {@link SpreadBootstrapTraits},
     * otherwise {@code null}. Useful for {@link MultiCurve} wiring.
     */
    public Handle< YieldTermStructure > spreadBaseCurve() {
        return spreadBaseCurve;
    }

    //
    // implements PiecewiseCurve
    //

    @Override
    public Traits traits() /* @ReadOnly */ {
        return traits;
    }

    @Override
    public Interpolator interpolator() /* @ReadOnly */ {
        return interpolator;
    }

    @Override
    public RateHelper[] instruments() /* @ReadOnly */ {
        return instruments;
    }

    @Override
    public double accuracy() {
        return accuracy;
    }

    public boolean isMoving() /* @ReadOnly */ {
        return moving;
    }

    @Override
    public Date maxDate() /* @ReadOnly */ {
        calculate();
        return baseCurve.maxDate();
    }

    @Override
    public double[] times() /* @ReadOnly */ {
        calculate();
        return baseCurve.times();
    }

    @Override
    public Date[] dates() /* @ReadOnly */ {
        calculate();
        return baseCurve.dates();
    }

    @Override
    public double[] data() /* @ReadOnly */ {
        calculate();
        return baseCurve.data();
    }

    @Override
    public List< Pair< Date, Double > > nodes() /* @ReadOnly */ {
        calculate();
        return baseCurve.nodes();
    }

    @Override
    public Date[] jumpDates() /* @ReadOnly */ {
        return ((AbstractYieldTermStructure) baseCurve).jumpDates();
    }

    @Override
    public double[] jumpTimes() /* @ReadOnly */ {
        return ((AbstractYieldTermStructure) baseCurve).jumpTimes();
    }

    @Override
    public void setData(final double[] data) {
        baseCurve.setData(data);
    }

    @Override
    public void setDates(final Date[] dates) {
        baseCurve.setDates(dates);
    }

    @Override
    public void setTimes(final double[] times) {
        baseCurve.setTimes(times);
    }

    @Override
    public void setMaxDate(final Date maxDate) {
        baseCurve.setMaxDate(maxDate);
    }

    @Override
    public Interpolation interpolation() {
        return baseCurve.interpolation();
    }

    @Override
    public void setInterpolation(final Interpolation interpolation) {
        baseCurve.setInterpolation(interpolation);
    }

    //
    // overrides LazyObject
    //

    @Override
    public void update() {
        if ( moving ) {
            baseCurve.update();
        }
        super.update();
    }

    // template definitions

    @Override
    public void performCalculations() /* @ReadOnly */ {
        // just delegate to the bootstrapper
        bootstrap.calculate();
    }

    //
    // implements MultiCurveBootstrapProvider — exposes the inner bootstrap as a MultiCurveBootstrapContributor
    // when the curve is bootstrapped with a compatible bootstrapper (currently {@link GlobalBootstrap}).
    // Returns null otherwise (e.g. when wired with IterativeBootstrap, which does not participate in the
    // multi-curve protocol). Mirrors C++ multicurve.cpp:37-43 dynamic_pointer_cast<MultiCurveBootstrapProvider>.
    //

    @Override
    public MultiCurveBootstrapContributor multiCurveBootstrapContributor() {
        return bootstrap instanceof MultiCurveBootstrapContributor
                ? (MultiCurveBootstrapContributor) bootstrap
                : null;
    }

    //
    // implements YieldTermStructure
    //

    @Override
    public double discount(final Date d, final boolean extrapolate) {
        // Phase 3e: route through calculate() so the bootstrap runs before the
        // base curve's interpolation is queried (mirrors C++ PiecewiseYieldCurve
        // overriding discountImpl, which forces the bootstrap on first read).
        calculate();
        return baseCurve.discount(d, extrapolate);
    }

    @Override
    public double discount(final Date d) {
        calculate();
        return baseCurve.discount(d);
    }

    @Override
    public double discount(final double t, final boolean extrapolate) {
        calculate();
        return baseCurve.discount(t, extrapolate);
    }

    @Override
    public double discount(final double t) {
        calculate();
        return baseCurve.discount(t);
    }

    // Phase 5e.5b-CFC-d-40: All forwardRate/zeroRate/parRate overrides must
    // invoke calculate() before delegating to baseCurve. In C++ only
    // discountImpl is overridden; forwardRate/zeroRate route through
    // discount() -> discountImpl(), which triggers the bootstrap. Java
    // overrides each method directly to delegate to baseCurve, so without
    // explicit calculate() the lazy bootstrap never runs and baseCurve's
    // dates array is still null on first read.

    @Override
    public InterestRate forwardRate(final Date d1, final Date d2, final DayCounter dayCounter, final Compounding comp,
            final Frequency freq, final boolean extrapolate) {
        calculate();
        return baseCurve.forwardRate(d1, d2, dayCounter, comp, freq, extrapolate);
    }

    @Override
    public InterestRate forwardRate(final Date d1, final Date d2, final DayCounter resultDayCounter,
            final Compounding comp, final Frequency freq) {
        calculate();
        return baseCurve.forwardRate(d1, d2, resultDayCounter, comp, freq);
    }

    @Override
    public InterestRate forwardRate(final Date d1, final Date d2, final DayCounter resultDayCounter,
            final Compounding comp) {
        calculate();
        return baseCurve.forwardRate(d1, d2, resultDayCounter, comp);
    }

    @Override
    public InterestRate forwardRate(final Date d, final Period p, final DayCounter dayCounter, final Compounding comp,
            final Frequency freq, final boolean extrapolate) {
        calculate();
        return baseCurve.forwardRate(d, p, dayCounter, comp, freq, extrapolate);
    }

    @Override
    public InterestRate forwardRate(final Date d, final Period p, final DayCounter resultDayCounter,
            final Compounding comp, final Frequency freq) {
        calculate();
        return baseCurve.forwardRate(d, p, resultDayCounter, comp, freq);
    }

    @Override
    public InterestRate forwardRate(final double time1, final double time2, final Compounding comp,
            final Frequency freq, final boolean extrapolate) {
        calculate();
        return baseCurve.forwardRate(time1, time2, comp, freq, extrapolate);
    }

    @Override
    public InterestRate forwardRate(final double t1, final double t2, final Compounding comp, final Frequency freq) {
        calculate();
        return baseCurve.forwardRate(t1, t2, comp, freq);
    }

    @Override
    public InterestRate forwardRate(final double t1, final double t2, final Compounding comp) {
        calculate();
        return baseCurve.forwardRate(t1, t2, comp);
    }

    @Override
    public double parRate(final Date[] dates, final Frequency freq, final boolean extrapolate) {
        calculate();
        return baseCurve.parRate(dates, freq, extrapolate);
    }

    @Override
    public double parRate(final double[] times, final Frequency frequency, final boolean extrapolate) {
        calculate();
        return baseCurve.parRate(times, frequency, extrapolate);
    }

    @Override
    public double parRate(final int tenor, final Date startDate, final Frequency freq, final boolean extrapolate) {
        calculate();
        return baseCurve.parRate(tenor, startDate, freq, extrapolate);
    }

    @Override
    public InterestRate zeroRate(final Date d, final DayCounter dayCounter, final Compounding comp,
            final Frequency freq, final boolean extrapolate) {
        calculate();
        return baseCurve.zeroRate(d, dayCounter, comp, freq, extrapolate);
    }

    @Override
    public InterestRate zeroRate(final Date d, final DayCounter resultDayCounter, final Compounding comp,
            final Frequency freq) {
        calculate();
        return baseCurve.zeroRate(d, resultDayCounter, comp, freq);
    }

    @Override
    public InterestRate zeroRate(final Date d, final DayCounter resultDayCounter, final Compounding comp) {
        calculate();
        return baseCurve.zeroRate(d, resultDayCounter, comp);
    }

    @Override
    public InterestRate zeroRate(final double time, final Compounding comp, final Frequency freq,
            final boolean extrapolate) {
        calculate();
        return baseCurve.zeroRate(time, comp, freq, extrapolate);
    }

    //
    // implements TermStructure
    //

    @Override
    public Calendar calendar() {
        return baseCurve.calendar();
    }

    @Override
    public DayCounter dayCounter() {
        return baseCurve.dayCounter();
    }

    @Override
    public double maxTime() {
        return baseCurve.maxTime();
    }

    @Override
    public Date referenceDate() {
        return baseCurve.referenceDate();
    }

    @Override
    public /*@Natural*/ int settlementDays() {
        return baseCurve.settlementDays();
    }

    @Override
    public double timeFromReference(final Date date) {
        return baseCurve.timeFromReference(date);
    }

    //
    // implements Extrapolator
    //

    @Override
    public boolean allowsExtrapolation() {
        return baseCurve.allowsExtrapolation();
    }

    @Override
    public void disableExtrapolation() {
        baseCurve.disableExtrapolation();
    }

    @Override
    public void enableExtrapolation() {
        baseCurve.enableExtrapolation();
    }

}
