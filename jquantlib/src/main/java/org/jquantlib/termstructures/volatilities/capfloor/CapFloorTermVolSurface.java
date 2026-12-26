/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
 */
/*
 Copyright (C) 2007 Ferdinando Ametrano
 Copyright (C) 2007 Katiuscia Manzoni

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.termstructures.volatilities.capfloor;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.BicubicSplineInterpolation;
import org.jquantlib.math.interpolations.Interpolation2D;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;

import java.util.ArrayList;
import java.util.List;

import static org.jquantlib.util.DataFormatters.ordinal;
import static org.jquantlib.util.DataFormatters.rate;

/**
 * Cap/floor smile-volatility surface.
 * <p>
 * Port of C++ QuantLib v1.42.1 {@code ql/termstructures/volatility/capfloor/capfloortermvolsurface.{hpp,cpp}}.
 * Bicubic-spline interpolation over the {@code (strike, optionTime) → vol} grid (the strike axis is x, the option-time
 * axis is y) — mirrors C++ which uses {@code BicubicSpline(strikes_, optionTimes_, vols_)}.
 *
 * <h3>Java port deviations from C++ v1.42.1</h3>
 * <ul>
 *  <li>Lazy semantics composed inline (calculated_ flag) rather than via
 *      LazyObject multi-inheritance — same pattern used by the curve sibling.</li>
 *  <li>The 2-D interpolator has extrapolation enabled at the
 *      {@code volatilityImpl} call site (true argument to op()), matching the
 *      C++ {@code interpolation_(strike, t, true)} call.</li>
 * </ul>
 */
public class CapFloorTermVolSurface extends CapFloorTermVolatilityStructure {

    //
    // private fields
    //

    private final int nOptionTenors_;
    private final List< Period > optionTenors_;
    private final Date[] optionDates_;
    private final double[] optionTimes_;
    private final int nStrikes_;
    private final double[] strikes_;
    private final List< List< Handle< ? extends Quote > > > volHandles_;
    private final Matrix vols_;
    /** Whether the volatilities were read since the last change; the class cannot extend LazyObject. */
    protected boolean calculated_;
    private Date evaluationDate_ = new Date();
    private Interpolation2D interpolation_;

    //
    // public constructors
    //

    /** Floating reference date, floating market data. */
    public CapFloorTermVolSurface(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] strikes,
            final List< List< Handle< ? extends Quote > > > vols, final DayCounter dc) {
        super(settlementDays, cal, bdc, dc);
        this.nOptionTenors_ = optionTenors.size();
        this.optionTenors_ = new ArrayList<>(optionTenors);
        this.optionDates_ = new Date[nOptionTenors_];
        this.optionTimes_ = new double[nOptionTenors_];
        this.nStrikes_ = strikes.length;
        this.strikes_ = strikes.clone();
        this.volHandles_ = new ArrayList<>(vols);
        this.vols_ = matrixFor(vols);
        readQuotes();
    }

    /** Floating reference date, floating market data, Actual/365 (Fixed). */
    public CapFloorTermVolSurface(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] strikes,
            final List< List< Handle< ? extends Quote > > > vols) {
        this(settlementDays, cal, bdc, optionTenors, strikes, vols, new Actual365Fixed());
    }

    /** Fixed reference date, floating market data. */
    public CapFloorTermVolSurface(final Date settlementDate, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] strikes,
            final List< List< Handle< ? extends Quote > > > vols, final DayCounter dc) {
        super(settlementDate, cal, bdc, dc);
        this.nOptionTenors_ = optionTenors.size();
        this.optionTenors_ = new ArrayList<>(optionTenors);
        this.optionDates_ = new Date[nOptionTenors_];
        this.optionTimes_ = new double[nOptionTenors_];
        this.nStrikes_ = strikes.length;
        this.strikes_ = strikes.clone();
        this.volHandles_ = new ArrayList<>(vols);
        this.vols_ = matrixFor(vols);
        readQuotes();
    }

    /** Fixed reference date, floating market data, Actual/365 (Fixed). */
    public CapFloorTermVolSurface(final Date settlementDate, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] strikes,
            final List< List< Handle< ? extends Quote > > > vols) {
        this(settlementDate, cal, bdc, optionTenors, strikes, vols, new Actual365Fixed());
    }

    /** Fixed reference date, fixed market data. */
    public CapFloorTermVolSurface(final Date settlementDate, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] strikes, final Matrix volatilities, final DayCounter dc) {
        super(settlementDate, cal, bdc, dc);
        this.nOptionTenors_ = optionTenors.size();
        this.optionTenors_ = new ArrayList<>(optionTenors);
        this.optionDates_ = new Date[nOptionTenors_];
        this.optionTimes_ = new double[nOptionTenors_];
        this.nStrikes_ = strikes.length;
        this.strikes_ = strikes.clone();
        this.volHandles_ = new ArrayList<>(nOptionTenors_);
        this.vols_ = volatilities.clone();
        makeQuotes();
    }

    /** Fixed reference date, fixed market data, Actual/365 (Fixed). */
    public CapFloorTermVolSurface(final Date settlementDate, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] strikes, final Matrix volatilities) {
        this(settlementDate, cal, bdc, optionTenors, strikes, volatilities, new Actual365Fixed());
    }

    /** Floating reference date, fixed market data. */
    public CapFloorTermVolSurface(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] strikes, final Matrix volatilities, final DayCounter dc) {
        super(settlementDays, cal, bdc, dc);
        this.nOptionTenors_ = optionTenors.size();
        this.optionTenors_ = new ArrayList<>(optionTenors);
        this.optionDates_ = new Date[nOptionTenors_];
        this.optionTimes_ = new double[nOptionTenors_];
        this.nStrikes_ = strikes.length;
        this.strikes_ = strikes.clone();
        this.volHandles_ = new ArrayList<>(nOptionTenors_);
        this.vols_ = volatilities.clone();
        makeQuotes();
    }

    /** Floating reference date, fixed market data, Actual/365 (Fixed). */
    public CapFloorTermVolSurface(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] strikes, final Matrix volatilities) {
        this(settlementDays, cal, bdc, optionTenors, strikes, volatilities, new Actual365Fixed());
    }

    private static Matrix matrixFor(final List< List< Handle< ? extends Quote > > > vols) {
        return new Matrix(vols.size(), vols.isEmpty() ? 0 : vols.get(0).size());
    }

    /** Last part of the constructors with quotes. */
    private void readQuotes() {
        checkInputs();
        initializeOptionDatesAndTimes();
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            QL.require(volHandles_.get(i).size() == nStrikes_, ordinal(i + 1) + " row of vol handles has size "
                    + volHandles_.get(i).size() + " instead of " + nStrikes_);
        }
        for ( final List< Handle< ? extends Quote > > row : volHandles_ ) {
            for ( final Handle< ? extends Quote > vol : row ) {
                vol.addObserver(this);
            }
        }
        readVolatilities();
        interpolate();
    }

    /** Last part of the constructors with numbers. */
    private void makeQuotes() {
        checkInputs();
        initializeOptionDatesAndTimes();
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            final List< Handle< ? extends Quote > > row = new ArrayList<>(nStrikes_);
            for ( int j = 0; j < nStrikes_; ++j ) {
                row.add(new Handle< Quote >(new SimpleQuote(vols_.get(i, j))));
            }
            volHandles_.add(row);
        }
        interpolate();
    }

    //
    // CapFloorTermVolatilityStructure interface
    //

    @Override
    public Date maxDate() {
        calculate();
        return optionDateFromTenor(optionTenors_.get(nOptionTenors_ - 1));
    }

    @Override
    public double minStrike() {
        return strikes_[0];
    }

    @Override
    public double maxStrike() {
        return strikes_[strikes_.length - 1];
    }

    //
    // inspectors
    //

    @Override
    protected double volatilityImpl(final double t, final double strike) {
        calculate();
        // Mirror C++: interpolation_(strike, t, true) — strike is x-axis.
        return interpolation_.op(strike, t, true);
    }

    public List< Period > optionTenors() {
        return optionTenors_;
    }

    public List< Date > optionDates() {
        calculate();
        return List.of(Dates.copy(optionDates_));
    }

    public double[] optionTimes() {
        calculate();
        return optionTimes_;
    }

    //
    // observer / lazy plumbing
    //

    public double[] strikes() {
        return strikes_;
    }

    @Override
    public void update() {
        // before the reference date is told of the change: the dates are one change behind, as in C++
        if ( isMoving() ) {
            final Date d = new Settings().evaluationDate();
            if ( !evaluationDate_.equals(d) ) {
                evaluationDate_ = d;
                initializeOptionDatesAndTimes();
            }
        }
        super.update();
        if ( calculated_ ) {
            calculated_ = false;
            notifyObservers();
        }
    }

    protected final void calculate() {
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

    //
    // helpers
    //

    protected void performCalculations() {
        readVolatilities();
        interpolation_.update();
    }

    private void readVolatilities() {
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            for ( int j = 0; j < nStrikes_; ++j ) {
                vols_.set(i, j, volHandles_.get(i).get(j).currentLink().value());
            }
        }
    }

    private void checkInputs() {
        checkTenors(optionTenors_, vols_.rows(), "volatility rows");
        QL.require(nStrikes_ == vols_.columns(),
                "mismatch between strikes(" + nStrikes_ + ") and vol columns (" + vols_.columns() + ")");
        for ( int j = 1; j < nStrikes_; ++j ) {
            if ( !(strikes_[j - 1] < strikes_[j]) ) {
                throw new LibraryException("non increasing strikes: " + ordinal(j) + " is " + rate(strikes_[j - 1])
                        + ", " + ordinal(j + 1) + " is " + rate(strikes_[j]));
            }
        }
    }

    static void checkTenors(final List< Period > tenors, final int volatilities, final String what) {
        QL.require(!tenors.isEmpty(), "empty option tenor vector");
        QL.require(tenors.size() == volatilities, "mismatch between number of option tenors (" + tenors.size()
                + ") and number of " + what + " (" + volatilities + ")");
        QL.require(tenors.get(0).gt(new Period(0, TimeUnit.Days)), "negative first option tenor: " + tenors.get(0));
        for ( int i = 1; i < tenors.size(); ++i ) {
            QL.require(tenors.get(i).gt(tenors.get(i - 1)), "non increasing option tenor: " + ordinal(i) + " is "
                    + tenors.get(i - 1) + ", " + ordinal(i + 1) + " is " + tenors.get(i));
        }
    }

    private void initializeOptionDatesAndTimes() {
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            optionDates_[i] = optionDateFromTenor(optionTenors_.get(i));
            optionTimes_[i] = timeFromReference(optionDates_[i]);
        }
    }

    private void interpolate() {
        final Array strikeAxis = new Array(strikes_);
        final Array timeAxis = new Array(optionTimes_);
        // Mirror C++: BicubicSpline over (strike-x, t-y, vols)
        // (cf. capfloortermvolsurface.cpp interpolate())
        interpolation_ = new BicubicSplineInterpolation(strikeAxis, timeAxis, vols_);
    }
}
