/*
 Copyright (C) 2011 Klaus Spanderen

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.methods.finitedifferences.utilities;

import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.Coupon;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.instruments.Swaption;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOpIterator;
import org.jquantlib.model.AffineModel;
import org.jquantlib.model.shortrate.onefactormodels.HullWhite;
import org.jquantlib.model.shortrate.onefactormodels.TermStructureConsistentModel;
import org.jquantlib.model.shortrate.twofactormodels.G2;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;

import java.util.Map;

import static org.jquantlib.util.DataFormatters.number;

/**
 * Value of a swap at an exercise date on the grid of an affine short-rate model, zero if negative. The discount and the
 * forward curve each come from a model of their own; the swap is rebuilt on the forward curve of the grid point.
 * <p>
 * Port of C++ {@code ql/methods/finitedifferences/utilities/fdmaffinemodelswapinnervalue.hpp}. C++ takes any
 * {@code FixedVsFloatingSwap}; {@link VanillaSwap} and {@link OvernightIndexedSwap} have no such base class here, hence
 * two constructors.
 *
 * @param <M> {@link HullWhite} or {@link G2}
 */
public class FdmAffineModelSwapInnerValue< M extends AffineModel & TermStructureConsistentModel >
        implements FdmInnerValueCalculator {

    private final RelinkableHandle< YieldTermStructure > disTs_ = new RelinkableHandle<>();
    private final RelinkableHandle< YieldTermStructure > fwdTs_ = new RelinkableHandle<>();
    private final M disModel_;
    private final M fwdModel_;
    private final Leg fixedLeg_;
    private final Leg floatingLeg_;
    private final VanillaSwap.Type type_;
    private final Map< Double, Date > exerciseDates_;
    private final FdmMesher mesher_;
    private final int direction_;

    public FdmAffineModelSwapInnerValue(final M disModel, final M fwdModel, final VanillaSwap swap,
            final Map< Double, Date > exerciseDates, final FdmMesher mesher, final int direction) {
        final VanillaSwap copy = new VanillaSwap(swap.type(), swap.nominal(), swap.fixedSchedule(), swap.fixedRate(),
                swap.fixedDayCount(), swap.floatingSchedule(), swap.iborIndex().clone(fwdTs_).currentLink(),
                swap.spread(), swap.floatingDayCount(), swap.paymentConvention());
        this.disModel_ = disModel;
        this.fwdModel_ = fwdModel;
        this.fixedLeg_ = copy.fixedLeg();
        this.floatingLeg_ = copy.floatingLeg();
        this.type_ = copy.type();
        this.exerciseDates_ = exerciseDates;
        this.mesher_ = mesher;
        this.direction_ = direction;
    }

    public FdmAffineModelSwapInnerValue(final M disModel, final M fwdModel, final OvernightIndexedSwap swap,
            final Map< Double, Date > exerciseDates, final FdmMesher mesher, final int direction) {
        final OvernightIndexedSwap copy = new OvernightIndexedSwap(swap.type(), swap.nominal(), swap.fixedSchedule(),
                swap.fixedRate(), swap.fixedDayCount(), swap.overnightSchedule(),
                (OvernightIndex) swap.overnightIndex().clone(fwdTs_).currentLink(), swap.spread(), swap.paymentLag(),
                swap.paymentConvention(), swap.paymentCalendar(), swap.telescopicValueDates(), swap.averagingMethod(),
                swap.lookbackDays(), swap.lockoutDays(), swap.applyObservationShift());
        this.disModel_ = disModel;
        this.fwdModel_ = fwdModel;
        this.fixedLeg_ = copy.fixedLeg();
        this.floatingLeg_ = copy.overnightLeg();
        this.type_ = copy.type();
        this.exerciseDates_ = exerciseDates;
        this.mesher_ = mesher;
        this.direction_ = direction;
    }

    /** For the underlying of a swaption, whichever of the two kinds it is. */
    public static < M extends AffineModel & TermStructureConsistentModel > FdmAffineModelSwapInnerValue< M > of(
            final M disModel, final M fwdModel, final Swaption.ArgumentsImpl arguments,
            final Map< Double, Date > exerciseDates, final FdmMesher mesher, final int direction) {
        return arguments.ois != null
                ? new FdmAffineModelSwapInnerValue<>(disModel, fwdModel, arguments.ois, exerciseDates, mesher,
                        direction)
                : new FdmAffineModelSwapInnerValue<>(disModel, fwdModel, arguments.swap, exerciseDates, mesher,
                        direction);
    }

    @Override
    public double innerValue(final FdmLinearOpIterator iter, final double t) {
        final Date exerciseDate = exerciseDates_.get(t);
        if ( !(exerciseDate != null) ) {
            throw new LibraryException("no exercise date at time " + number(t));
        }

        final Array disRate = getState(disModel_, t, iter);
        final Array fwdRate = getState(fwdModel_, t, iter);
        if ( disTs_.empty() || !exerciseDate.eq(disTs_.currentLink().referenceDate()) ) {
            disTs_.linkTo(curve(disModel_, disRate, exerciseDate));
            fwdTs_.linkTo(curve(fwdModel_, fwdRate, exerciseDate));
        } else {
            ((FdmAffineModelTermStructure) disTs_.currentLink()).setVariable(disRate);
            ((FdmAffineModelTermStructure) fwdTs_.currentLink()).setVariable(fwdRate);
        }

        double npv = 0.0;
        for ( final CashFlow flow : fixedLeg_ ) {
            npv -= value(flow, exerciseDate);
        }
        for ( final CashFlow flow : floatingLeg_ ) {
            npv += value(flow, exerciseDate);
        }
        return CppMath.max(0.0, type_ == VanillaSwap.Type.Receiver ? -npv : npv);
    }

    private double value(final CashFlow flow, final Date exerciseDate) {
        return ((Coupon) flow).accrualStartDate().ge(exerciseDate)
                ? flow.amount() * disTs_.currentLink().discount(flow.date()) : 0.0;
    }

    private FdmAffineModelTermStructure curve(final M model, final Array rate, final Date exerciseDate) {
        final YieldTermStructure ts = model.termStructure().currentLink();
        return new FdmAffineModelTermStructure(rate, ts.calendar(), ts.dayCounter(), exerciseDate, ts.referenceDate(),
                model);
    }

    @Override
    public double avgInnerValue(final FdmLinearOpIterator iter, final double t) {
        return innerValue(iter, t);
    }

    private Array getState(final M model, final double t, final FdmLinearOpIterator iter) {
        if ( model instanceof final HullWhite hullWhite ) {
            return new Array(new double[] { hullWhite.dynamics()
                    .shortRate(t, mesher_.location(iter, direction_)) });
        }
        if ( model instanceof G2 ) {
            return new Array(new double[] { mesher_.location(iter, direction_),
                    mesher_.location(iter, direction_ + 1) });
        }
        throw new LibraryException("no grid state for " + model.getClass().getSimpleName());
    }
}
