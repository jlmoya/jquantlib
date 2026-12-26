/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 JQuantLib is based on QuantLib. http://quantlib.org/
*/

/*
 Copyright (C) 2007 Cristina Duminuco
 Copyright (C) 2007 Ferdinando Ametrano

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/

package org.jquantlib.experimental.volatility;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.AbcdInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

import static org.jquantlib.util.DataFormatters.ordinal;

/**
 * Abcd-interpolated at-the-money (no-smile) volatility curve.
 *
 * <p>Faithful port of QuantLib v1.42.1
 * {@code ql/experimental/volatility/abcdatmvolcurve.{hpp,cpp}}. Wraps an
 * {@link AbcdInterpolation} fit over the subset of (optionTenor, ATM vol) pairs
 * flagged for inclusion; queries at arbitrary times use the calibrated Abcd
 * function value scaled by a linear-interpolated correction factor
 * {@code k(t) = blackVol[i] / value(t[i])}.
 *
 * <p>Java port simplifications:
 * <ul>
 *   <li>C++ double-inherits from {@code BlackAtmVolCurve} and
 *       {@code LazyObject}; Java single-inheritance keeps
 *       {@link BlackAtmVolCurve} as the parent and re-runs
 *       {@link #performCalculations()} eagerly whenever a market quote
 *       changes (mirrors {@code SabrInterpolatedSmileSection}'s strategy).</li>
 *   <li>Quote-observer wiring uses {@link Observer} directly; the
 *       {@code performCalculations()} hook re-snapshots vols and updates the
 *       Abcd fit.</li>
 * </ul>
 */
public class AbcdAtmVolCurve extends BlackAtmVolCurve {

    private final int nOptionTenors_;
    private final List< Period > optionTenors_;
    private final List< Period > actualOptionTenors_;
    private final List< Date > optionDates_;
    private final List< Double > optionTimes_;
    /** the interpolation reads these times and {@link #actualVols_} again whenever it is updated */
    private final Array actualOptionTimes_;
    private final List< Handle< Quote > > volHandles_;
    private final List< Double > vols_;
    private final Array actualVols_;
    private final List< Boolean > inclusionInInterpolation_;

    private final AbcdInterpolation interpolation_;
    /** null until the first notification */
    private Date evaluationDate_;
    private boolean calculated_;

    public AbcdAtmVolCurve(final int settlementDays, final Calendar cal, final List< Period > optionTenors,
            final List< Handle< Quote > > volsHandles) {
        this(settlementDays, cal, optionTenors, volsHandles, singletonInclusion(true), BusinessDayConvention.Following,
                new Actual365Fixed());
    }

    public AbcdAtmVolCurve(final int settlementDays, final Calendar cal, final List< Period > optionTenors,
            final List< Handle< Quote > > volsHandles, final List< Boolean > inclusionFlag) {
        this(settlementDays, cal, optionTenors, volsHandles, inclusionFlag, BusinessDayConvention.Following);
    }

    public AbcdAtmVolCurve(final int settlementDays, final Calendar cal, final List< Period > optionTenors,
            final List< Handle< Quote > > volsHandles, final List< Boolean > inclusionFlag,
            final BusinessDayConvention bdc) {
        this(settlementDays, cal, optionTenors, volsHandles, inclusionFlag, bdc, new Actual365Fixed());
    }

    public AbcdAtmVolCurve(final int settlementDays, final Calendar cal, final List< Period > optionTenors,
            final List< Handle< Quote > > volsHandles, final List< Boolean > inclusionFlag,
            final BusinessDayConvention bdc, final DayCounter dc) {
        super(settlementDays, cal, bdc, dc);

        this.nOptionTenors_ = optionTenors.size();
        this.optionTenors_ = new ArrayList<>(optionTenors);
        this.actualOptionTenors_ = new ArrayList<>(nOptionTenors_);
        this.optionDates_ = new ArrayList<>(nOptionTenors_);
        this.optionTimes_ = new ArrayList<>(nOptionTenors_);
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            optionDates_.add(null);
            optionTimes_.add(0.0);
        }
        this.volHandles_ = new ArrayList<>(volsHandles);
        this.vols_ = new ArrayList<>(volsHandles.size());
        for ( int i = 0; i < volsHandles.size(); ++i ) {
            vols_.add(0.0);
        }
        this.inclusionInInterpolation_ = new ArrayList<>(inclusionFlag);

        checkInputs();
        final int included = (int) inclusionInInterpolation_.stream().filter(b -> b).count();
        this.actualOptionTimes_ = new Array(included);
        this.actualVols_ = new Array(included);
        initializeOptionDatesAndTimes();
        initializeVolatilities();
        for ( final Handle< Quote > h : volHandles_ ) {
            h.addObserver(this);
        }
        this.interpolation_ = new AbcdInterpolation(actualOptionTimes_, actualVols_);
    }

    private static List< Boolean > singletonInclusion(final boolean v) {
        final List< Boolean > l = new ArrayList<>(1);
        l.add(v);
        return l;
    }

    private void checkInputs() {
        QL.require(!optionTenors_.isEmpty(), "empty option tenor vector");
        QL.require(nOptionTenors_ == vols_.size(),
                "mismatch between number of option tenors (" + nOptionTenors_ + ") and number of volatilities ("
                        + vols_.size() + ")");
        QL.require(optionTenors_.get(0).gt(new Period(0, TimeUnit.Days)),
                "negative first option tenor: " + optionTenors_.get(0));
        for ( int i = 1; i < nOptionTenors_; ++i ) {
            QL.require(optionTenors_.get(i).gt(optionTenors_.get(i - 1)),
                    "non increasing option tenor: " + ordinal(i) + " is " + optionTenors_.get(i - 1) + ", "
                            + ordinal(i + 1) + " is " + optionTenors_.get(i));
        }
        if ( inclusionInInterpolation_.size() == 1 ) {
            final boolean v = inclusionInInterpolation_.get(0);
            for ( int j = 1; j < nOptionTenors_; ++j ) {
                inclusionInInterpolation_.add(v);
            }
        } else {
            QL.require(nOptionTenors_ == inclusionInInterpolation_.size(),
                    "mismatch between number of option tenors (" + nOptionTenors_ + ") and number of inclusion's flags ("
                            + inclusionInInterpolation_.size() + ")");
        }
    }

    private void initializeOptionDatesAndTimes() {
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            optionDates_.set(i, optionDateFromTenor(optionTenors_.get(i)));
            optionTimes_.set(i, timeFromReference(optionDates_.get(i)));
        }
        int included = 0;
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            if ( inclusionInInterpolation_.get(i) ) {
                actualOptionTimes_.set(included++, optionTimes_.get(i));
                // as in C++, the tenors of earlier evaluation dates stay in the list
                actualOptionTenors_.add(optionTenors_.get(i));
            }
        }
    }

    private void initializeVolatilities() {
        int included = 0;
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            vols_.set(i, volHandles_.get(i).currentLink().value());
            if ( inclusionInInterpolation_.get(i) ) {
                actualVols_.set(included++, vols_.get(i));
            }
        }
    }

    /**
     * Fits the curve to the current volatilities, starting from the last coefficients.
     */
    public void performCalculations() {
        initializeVolatilities();
        interpolation_.update();
    }

    private void calculate() {
        if ( !calculated_ ) {
            calculated_ = true;
            try {
                performCalculations();
            } catch ( final RuntimeException e ) {
                calculated_ = false;
                throw e;
            }
        }
    }

    @Override
    public void update() {
        // recalculate dates if necessary; as in C++, before the reference date moves
        final Date d = new Settings().evaluationDate();
        if ( evaluationDate_ == null || !evaluationDate_.eq(d) ) {
            evaluationDate_ = d.clone();
            initializeOptionDatesAndTimes();
        }
        super.update();
        if ( calculated_ ) {
            calculated_ = false;
            notifyObservers();
        }
    }

    @Override
    public Date maxDate() {
        calculate();
        return optionDateFromTenor(optionTenors_.get(optionTenors_.size() - 1));
    }

    @Override
    public double minStrike() {
        return Constants.QL_MIN_REAL;
    }

    @Override
    public double maxStrike() {
        return Constants.QL_MAX_REAL;
    }

    @Override
    protected double atmVarianceImpl(final double t) {
        final double vol = atmVolImpl(t);
        return vol * vol * t;
    }

    @Override
    protected double atmVolImpl(final double t) {
        calculate();
        return k(t) * interpolation_.op(t, true);
    }

    // --- Inspectors mirroring C++ inline accessors ---

    public List< Period > optionTenors() {
        return optionTenors_;
    }

    public List< Period > optionTenorsInInterpolation() {
        return actualOptionTenors_;
    }

    public List< Date > optionDates() {
        return Dates.copy(optionDates_);
    }

    public List< Double > optionTimes() {
        return optionTimes_;
    }

    public List< Double > k() {
        return interpolation_.k();
    }

    public double k(final double t) {
        return interpolation_.k(t, actualOptionTimes_, actualOptionTimes_);
    }

    public double a() {
        return interpolation_.a();
    }

    public double b() {
        return interpolation_.b();
    }

    public double c() {
        return interpolation_.c();
    }

    public double d() {
        return interpolation_.d();
    }

    public double rmsError() {
        return interpolation_.rmsError();
    }

    public double maxError() {
        return interpolation_.maxError();
    }

    public EndCriteria.Type endCriteria() {
        return interpolation_.endCriteria();
    }

    @Override
    public void accept(final PolymorphicVisitor pv) {
        final Visitor< AbcdAtmVolCurve > v = (pv != null) ? pv.visitor(AbcdAtmVolCurve.class) : null;
        if ( v != null ) {
            v.visit(this);
        } else {
            throw new LibraryException("not a AbcdAtmVolCurve visitor");
        }
    }
}
