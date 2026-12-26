/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
 */
/*
 Copyright (C) 2007 Ferdinando Ametrano
 Copyright (C) 2007 Katiuscia Manzoni
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004, 2005 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.termstructures.volatilities.capfloor;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.CubicInterpolation;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.time.Period;

import java.util.ArrayList;
import java.util.List;

/**
 * Cap/floor at-the-money term-volatility vector.
 * <p>
 * Port of C++ QuantLib v1.42.1 {@code ql/termstructures/volatility/capfloor/capfloortermvolcurve.{hpp,cpp}}. Provides
 * ATM cap/floor vol via cubic-spline interpolation (natural BC: zero second derivative at both ends) over the
 * {@code (optionTime[i], vol[i])} grid.
 *
 * <h3>Java port deviations from C++ v1.42.1</h3>
 * <ul>
 *  <li>The C++ class multiply-inherits from {@code LazyObject} +
 *      {@code CapFloorTermVolatilityStructure}; Java composes lazy semantics
 *      inline (a {@code calculated_} flag), mirroring the pattern used in
 *      {@code SwaptionVolatilityDiscrete}.</li>
 * </ul>
 */
public class CapFloorTermVolCurve extends CapFloorTermVolatilityStructure {

    //
    // private fields
    //

    private final int nOptionTenors_;
    private final List< Period > optionTenors_;
    private final Date[] optionDates_;
    private final double[] optionTimes_;
    private final List< Handle< ? extends Quote > > volHandles_;
    private final double[] vols_;
    /** Whether the volatilities were read since the last change; the class cannot extend LazyObject. */
    protected boolean calculated_;
    private Date evaluationDate_ = new Date();
    private Interpolation interpolation_;

    //
    // public constructors
    //

    /** Floating reference date, floating market data. */
    public CapFloorTermVolCurve(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final List< Handle< ? extends Quote > > vols, final DayCounter dc) {
        super(settlementDays, cal, bdc, dc);
        this.nOptionTenors_ = optionTenors.size();
        this.optionTenors_ = new ArrayList<>(optionTenors);
        this.optionDates_ = new Date[nOptionTenors_];
        this.optionTimes_ = new double[nOptionTenors_];
        this.volHandles_ = new ArrayList<>(vols);
        this.vols_ = new double[vols.size()];
        initialize();
        for ( final Handle< ? extends Quote > vol : volHandles_ ) {
            vol.addObserver(this);
        }
    }

    /** Floating reference date, floating market data, Actual/365 (Fixed). */
    public CapFloorTermVolCurve(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final List< Handle< ? extends Quote > > vols) {
        this(settlementDays, cal, bdc, optionTenors, vols, new Actual365Fixed());
    }

    /** Fixed reference date, floating market data. */
    public CapFloorTermVolCurve(final Date settlementDate, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final List< Handle< ? extends Quote > > vols, final DayCounter dc) {
        super(settlementDate, cal, bdc, dc);
        this.nOptionTenors_ = optionTenors.size();
        this.optionTenors_ = new ArrayList<>(optionTenors);
        this.optionDates_ = new Date[nOptionTenors_];
        this.optionTimes_ = new double[nOptionTenors_];
        this.volHandles_ = new ArrayList<>(vols);
        this.vols_ = new double[vols.size()];
        initialize();
        for ( final Handle< ? extends Quote > vol : volHandles_ ) {
            vol.addObserver(this);
        }
    }

    /** Fixed reference date, floating market data, Actual/365 (Fixed). */
    public CapFloorTermVolCurve(final Date settlementDate, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final List< Handle< ? extends Quote > > vols) {
        this(settlementDate, cal, bdc, optionTenors, vols, new Actual365Fixed());
    }

    /** Fixed reference date, fixed market data. */
    public CapFloorTermVolCurve(final Date settlementDate, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] vols, final DayCounter dc) {
        super(settlementDate, cal, bdc, dc);
        this.nOptionTenors_ = optionTenors.size();
        this.optionTenors_ = new ArrayList<>(optionTenors);
        this.optionDates_ = new Date[nOptionTenors_];
        this.optionTimes_ = new double[nOptionTenors_];
        this.volHandles_ = quotesOf(vols);
        this.vols_ = vols.clone();
        initialize();
    }

    /** Fixed reference date, fixed market data, Actual/365 (Fixed). */
    public CapFloorTermVolCurve(final Date settlementDate, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] vols) {
        this(settlementDate, cal, bdc, optionTenors, vols, new Actual365Fixed());
    }

    /** Floating reference date, fixed market data. */
    public CapFloorTermVolCurve(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] vols, final DayCounter dc) {
        super(settlementDays, cal, bdc, dc);
        this.nOptionTenors_ = optionTenors.size();
        this.optionTenors_ = new ArrayList<>(optionTenors);
        this.optionDates_ = new Date[nOptionTenors_];
        this.optionTimes_ = new double[nOptionTenors_];
        this.volHandles_ = quotesOf(vols);
        this.vols_ = vols.clone();
        initialize();
    }

    /** Floating reference date, fixed market data, Actual/365 (Fixed). */
    public CapFloorTermVolCurve(final int settlementDays, final Calendar cal, final BusinessDayConvention bdc,
            final List< Period > optionTenors, final double[] vols) {
        this(settlementDays, cal, bdc, optionTenors, vols, new Actual365Fixed());
    }

    private static List< Handle< ? extends Quote > > quotesOf(final double[] vols) {
        final List< Handle< ? extends Quote > > quotes = new ArrayList<>(vols.length);
        for ( final double vol : vols ) {
            quotes.add(new Handle< Quote >(new SimpleQuote(vol)));
        }
        return quotes;
    }

    private void initialize() {
        CapFloorTermVolSurface.checkTenors(optionTenors_, vols_.length, "volatilities");
        initializeOptionDatesAndTimes();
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
        return Constants.QL_MIN_REAL;
    }

    @Override
    public double maxStrike() {
        return Constants.QL_MAX_REAL;
    }

    @Override
    protected double volatilityImpl(final double t, final double strike) {
        calculate();
        return interpolation_.op(t, true);
    }

    //
    // inspectors
    //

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

    protected void performCalculations() {
        for ( int i = 0; i < vols_.length; ++i ) {
            vols_[i] = volHandles_.get(i).currentLink().value();
        }
        interpolation_.update();
    }

    //
    // helpers
    //

    private void initializeOptionDatesAndTimes() {
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            optionDates_[i] = optionDateFromTenor(optionTenors_.get(i));
            optionTimes_[i] = timeFromReference(optionDates_[i]);
        }
    }

    /**
     * Build a natural-BC cubic spline over (optionTimes_, vols_). Mirror of C++
     * {@code CapFloorTermVolCurve::interpolate()}:
     * {@code CubicInterpolation::Spline / monotonic=false / SecondDerivative=0 at both ends}.
     */
    private void interpolate() {
        final Array x = new Array(optionTimes_);
        final Array y = new Array(vols_);
        interpolation_ = new CubicInterpolation(x, y, CubicInterpolation.DerivativeApprox.Spline, false,
                CubicInterpolation.BoundaryCondition.SecondDerivative, 0.0,
                CubicInterpolation.BoundaryCondition.SecondDerivative, 0.0);
    }
}
