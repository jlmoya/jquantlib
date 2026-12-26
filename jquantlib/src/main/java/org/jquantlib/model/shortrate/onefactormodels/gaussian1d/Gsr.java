/*
 Copyright (C) 2026 JQuantLib contributors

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
 Copyright (C) 2013, 2015 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.
*/

package org.jquantlib.model.shortrate.onefactormodels.gaussian1d;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.Constraint;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.model.BlackCalibrationHelper;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.model.Parameter;
import org.jquantlib.model.PiecewiseConstantParameter;
import org.jquantlib.processes.gsr.GsrProcess;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.util.Observer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.jquantlib.util.DataFormatters.number;

/**
 * One-factor GSR (Gaussian Short Rate) model in the forward measure.
 * <p>
 * Java port of QuantLib v1.42.1 {@code ql/models/shortrate/onefactormodels/gsr.{hpp,cpp}} (commit
 * {@code 099987f0ca2c11c505dc4348cdb9ce01a598e1e5}). Phase 2j WI-1.3.
 * <p>
 * <b>Multiple-inheritance note.</b> The C++ {@code Gsr} inherits from both
 * {@code Gaussian1dModel} and {@code CalibratedModel}. Java cannot do this directly, and {@link Gaussian1dModel} (per
 * WI-1.1's design decision) extends {@link org.jquantlib.util.LazyObject} only; it holds the parameters of the
 * calibration, here the reversion and then the volatility.
 * <p>
 * <b>Friend pattern.</b> The C++ {@code GsrProcess} uses {@code friend class Gsr}
 * to expose package-private setVols/setReversions/setTimes mutators. Java has no friend mechanism and
 * {@link GsrProcess} lives in a different package, so those setters are public — see the alignment commit on
 * {@code GsrProcess.java}.
 *
 * @author Peter Caspers (C++ original)
 * @author JQuantLib contributors (Java port)
 */
public class Gsr extends Gaussian1dModel {

    private final List< Handle< Quote > > volatilities_;
    private final List< Handle< Quote > > reversions_;

    //
    // ──────────────────────────────────────────────────────────────────────
    //   Per-step Quote handles + step dates
    // ──────────────────────────────────────────────────────────────────────
    //
    private final List< Date > volstepdates_;
    /**
     * Reversion parameter. May be a {@link ConstantParameter} (single reversion) or a
     * {@link PiecewiseConstantParameter} (one reversion per vol step).
     */
    private Parameter reversion_;
    /** Forwards Quote-update notifications to {@link #updateReversion()}. */
    private final Observer reversionObserver_ = new ReversionObserver(this::updateReversion);
    /** Sigma (volatility) parameter — always a {@link PiecewiseConstantParameter}. */
    private Parameter sigma_;

    //
    // ──────────────────────────────────────────────────────────────────────
    //   Private observers — wire each Quote's notification to the model
    // ──────────────────────────────────────────────────────────────────────
    //
    /** Forwards Quote-update notifications to {@link #updateVolatility()}. */
    private final Observer volatilityObserver_ = new VolatilityObserver(this::updateVolatility);
    /** Cached step times (computed via termStructure().timeFromReference). */
    private double[] volsteptimes_;

    //
    // ──────────────────────────────────────────────────────────────────────
    //   Constructors (4 variants, mirror gsr.cpp 1:1)
    // ──────────────────────────────────────────────────────────────────────
    //

    /** Constant mean reversion, real-valued vols. T defaults to 60.0. */
    public Gsr(final Handle< YieldTermStructure > termStructure, final List< Date > volstepdates,
            final double[] volatilities, final double reversion) {
        this(termStructure, volstepdates, volatilities, reversion, 60.0);
    }

    /** Constant mean reversion, real-valued vols. */
    public Gsr(final Handle< YieldTermStructure > termStructure, final List< Date > volstepdates,
            final double[] volatilities, final double reversion, final double T) {
        super(termStructure);
        QL.require(termStructure != null && !termStructure.empty(), "yield term structure handle is empty");

        this.volstepdates_ = Dates.copy(volstepdates);
        this.volatilities_ = new ArrayList<>(volatilities.length);
        for ( int i = 0; i < volatilities.length; i++ ) {
            volatilities_.add(new Handle< Quote >(new SimpleQuote(volatilities[i])));
        }
        this.reversions_ = new ArrayList<>(1);
        reversions_.add(new Handle< Quote >(new SimpleQuote(reversion)));

        initialize(T);
    }

    /** Piecewise-constant mean reversion (per vol step), real-valued. T=60.0. */
    public Gsr(final Handle< YieldTermStructure > termStructure, final List< Date > volstepdates,
            final double[] volatilities, final double[] reversions) {
        this(termStructure, volstepdates, volatilities, reversions, 60.0);
    }

    /** Piecewise-constant mean reversion (per vol step), real-valued. */
    public Gsr(final Handle< YieldTermStructure > termStructure, final List< Date > volstepdates,
            final double[] volatilities, final double[] reversions, final double T) {
        super(termStructure);
        QL.require(termStructure != null && !termStructure.empty(), "yield term structure handle is empty");

        this.volstepdates_ = Dates.copy(volstepdates);
        this.volatilities_ = new ArrayList<>(volatilities.length);
        for ( int i = 0; i < volatilities.length; i++ ) {
            volatilities_.add(new Handle< Quote >(new SimpleQuote(volatilities[i])));
        }
        this.reversions_ = new ArrayList<>(reversions.length);
        for ( int i = 0; i < reversions.length; i++ ) {
            reversions_.add(new Handle< Quote >(new SimpleQuote(reversions[i])));
        }

        initialize(T);
    }

    /** Constant mean reversion with floating Quote-backed vols. T=60.0. */
    public Gsr(final Handle< YieldTermStructure > termStructure, final List< Date > volstepdates,
            final List< Handle< Quote > > volatilities, final Handle< Quote > reversion) {
        this(termStructure, volstepdates, volatilities, reversion, 60.0);
    }

    /** Constant mean reversion with floating Quote-backed vols. */
    public Gsr(final Handle< YieldTermStructure > termStructure, final List< Date > volstepdates,
            final List< Handle< Quote > > volatilities, final Handle< Quote > reversion, final double T) {
        super(termStructure);
        QL.require(termStructure != null && !termStructure.empty(), "yield term structure handle is empty");

        this.volstepdates_ = Dates.copy(volstepdates);
        this.volatilities_ = new ArrayList<>(volatilities);
        this.reversions_ = new ArrayList<>(1);
        reversions_.add(reversion);

        initialize(T);
    }

    /** Piecewise-constant Quote-backed reversion + vols. T=60.0. */
    public Gsr(final Handle< YieldTermStructure > termStructure, final List< Date > volstepdates,
            final List< Handle< Quote > > volatilities, final List< Handle< Quote > > reversions) {
        this(termStructure, volstepdates, volatilities, reversions, 60.0);
    }

    /** Piecewise-constant Quote-backed reversion + vols. */
    public Gsr(final Handle< YieldTermStructure > termStructure, final List< Date > volstepdates,
            final List< Handle< Quote > > volatilities, final List< Handle< Quote > > reversions, final double T) {
        super(termStructure);
        QL.require(termStructure != null && !termStructure.empty(), "yield term structure handle is empty");

        this.volstepdates_ = Dates.copy(volstepdates);
        this.volatilities_ = new ArrayList<>(volatilities);
        this.reversions_ = new ArrayList<>(reversions);

        initialize(T);
    }

    //
    // ──────────────────────────────────────────────────────────────────────
    //   Initialization (mirror gsr.cpp Gsr::initialize)
    // ──────────────────────────────────────────────────────────────────────
    //

    private static double[] arrayCopy(final Array a) {
        final double[] out = new double[a.size()];
        for ( int i = 0; i < out.length; i++ )
            out[i] = a.get(i);
        return out;
    }

    private void initialize(final double T) {
        // updateTimes() needs an array of the right size before it indexes into it
        volsteptimes_ = new double[volstepdates_.size()];
        updateTimes();

        QL.require(volatilities_.size() == volsteptimes_.length + 1,
                "there must be n+1 volatilities (%d) for n volatility step times (%d)", volatilities_.size(),
                volsteptimes_.length);

        QL.require(reversions_.size() == 1 || reversions_.size() == volsteptimes_.length + 1,
                "there must be 1 or n+1 reversions (%d) for n volatility step times (%d)", reversions_.size(),
                volsteptimes_.length);

        if ( reversions_.size() == 1 ) {
            reversion_ = new ConstantParameter(reversions_.get(0).currentLink().value(), new NoConstraint());
        } else {
            reversion_ = new PiecewiseConstantParameter(volsteptimes_);
            for ( int i = 0; i < reversion_.size(); i++ ) {
                reversion_.setParam(i, reversions_.get(i).currentLink().value());
            }
        }
        setArgument(0, reversion_);

        sigma_ = new PiecewiseConstantParameter(volsteptimes_);
        for ( int i = 0; i < sigma_.size(); i++ ) {
            sigma_.setParam(i, volatilities_.get(i).currentLink().value());
        }
        setArgument(1, sigma_);

        // Build the state process. Note: this assigns to the protected
        // stateProcess_ field defined in Gaussian1dModel.
        stateProcess_ = new GsrProcess(volsteptimes_, arrayCopy(sigma_.params()), arrayCopy(reversion_.params()), T);

        // termStructure() observer registration is already done by
        // Gaussian1dModel's constructor; no need to repeat.

        // C++ deliberately does NOT register with stateProcess_ to avoid
        // an infinite notification loop — the Gsr model owns the process
        // lifecycle and pushes parameter changes into it explicitly.

        for ( Handle< Quote > r : reversions_ ) {
            r.addObserver(reversionObserver_);
        }
        for ( Handle< Quote > v : volatilities_ ) {
            v.addObserver(volatilityObserver_);
        }
    }

    //
    // ──────────────────────────────────────────────────────────────────────
    //   Update flow (mirror gsr.cpp Gsr::update / updateTimes / etc.)
    // ──────────────────────────────────────────────────────────────────────
    //

    private void updateTimes() {
        final YieldTermStructure ts = termStructure().currentLink();
        // Resize defensively in case volstepdates_ changed (no public mutator,
        // but kept for parity with C++).
        if ( volsteptimes_ == null || volsteptimes_.length != volstepdates_.size() ) {
            volsteptimes_ = new double[volstepdates_.size()];
        }
        for ( int j = 0; j < volstepdates_.size(); j++ ) {
            volsteptimes_[j] = ts.timeFromReference(volstepdates_.get(j));
            if ( j == 0 ) {
                if ( !(volsteptimes_[0] > 0.0) ) {
                    throw new LibraryException("volsteptimes must be positive (" + number(volsteptimes_[0]) + ")");
                }
            } else {
                if ( !(volsteptimes_[j] > volsteptimes_[j - 1]) ) {
                    throw new LibraryException("volsteptimes must be strictly increasing ("
                            + number(volsteptimes_[j - 1]) + "@" + (j - 1) + ", " + number(volsteptimes_[j]) + "@" + j
                            + ")");
                }
            }
        }
        if ( stateProcess_ != null ) {
            final GsrProcess p = (GsrProcess) stateProcess_;
            p.flushCache();
            p.setTimes(volsteptimes_.clone());
        }
    }

    private void updateVolatility() {
        for ( int i = 0; i < sigma_.size(); i++ ) {
            sigma_.setParam(i, volatilities_.get(i).currentLink().value());
        }
        ((GsrProcess) stateProcess_).setVols(arrayCopy(sigma_.params()));
        update();
    }

    private void updateReversion() {
        for ( int i = 0; i < reversion_.size(); i++ ) {
            reversion_.setParam(i, reversions_.get(i).currentLink().value());
        }
        ((GsrProcess) stateProcess_).setReversions(arrayCopy(reversion_.params()));
        update();
    }

    /**
     * Mirrors C++ {@code Gsr::update()}: flush the GSR process cache and delegate to
     * {@link org.jquantlib.util.LazyObject}'s update flow which marks the model dirty and notifies observers (parity
     * with the C++ {@code LazyObject::update()} call at the bottom of {@code Gsr::update}).
     */
    @Override
    public void update() {
        if ( stateProcess_ != null ) {
            ((GsrProcess) stateProcess_).flushCache();
            stateProcess_.notifyObservers();
        }
        super.update();
    }

    @Override
    protected void generateArguments() {
        final GsrProcess p = (GsrProcess) stateProcess_;
        p.flushCache();
        p.setVols(arrayCopy(sigma_.params()));
        p.setReversions(arrayCopy(reversion_.params()));
        notifyObservers();
    }

    @Override
    protected void performCalculations() {
        super.performCalculations();
        updateTimes();
    }

    //
    // ──────────────────────────────────────────────────────────────────────
    //   numeraireImpl / zerobondImpl  (overrides Gaussian1dModel hooks)
    // ──────────────────────────────────────────────────────────────────────
    //

    @Override
    protected double zerobondImpl(final double T, final double t, final double y,
            final Handle< YieldTermStructure > yts) {
        calculate();

        if ( t == 0.0 ) {
            // C++: yts.empty() ? this->termStructure()->discount(T, true)
            //                  : yts->discount(T, true)
            final YieldTermStructure ts = (yts == null || yts.empty())
                    ? termStructure().currentLink()
                    : yts.currentLink();
            return ts.discount(T, true);
        }

        final GsrProcess p = (GsrProcess) stateProcess_;

        // x = y * stdDev(0, 0, t) + expectation(0, 0, t)
        final double x = y * stateProcess_.stdDeviation(0.0, 0.0, t) + stateProcess_.expectation(0.0, 0.0, t);
        final double gtT = p.G(t, T, x);

        final double d;
        if ( yts == null || yts.empty() ) {
            final YieldTermStructure ts = termStructure().currentLink();
            d = ts.discount(T, true) / ts.discount(t, true);
        } else {
            final YieldTermStructure other = yts.currentLink();
            d = other.discount(T, true) / other.discount(t, true);
        }

        // d * exp(-x*gtT - 0.5 * y(t) * gtT^2)
        return d * JQuantMath.exp(-x * gtT - 0.5 * p.y(t) * gtT * gtT);
    }

    @Override
    protected double numeraireImpl(final double t, final double y, final Handle< YieldTermStructure > yts) {
        calculate();

        final GsrProcess p = (GsrProcess) stateProcess_;
        final double T = p.getForwardMeasureTime();

        if ( t == 0.0 ) {
            final YieldTermStructure ts = (yts == null || yts.empty())
                    ? termStructure().currentLink()
                    : yts.currentLink();
            // C++ branch difference (mirrored verbatim):
            // - empty yts: discount(T, true)  (extrapolation allowed)
            // - non-empty yts: discount(T)    (no explicit extrapolation flag)
            if ( yts == null || yts.empty() ) {
                return ts.discount(T, true);
            }
            return ts.discount(T);
        }
        return zerobond(T, t, y, yts);
    }

    //
    // ──────────────────────────────────────────────────────────────────────
    //   Inspectors (mirror gsr.hpp inline accessors)
    // ──────────────────────────────────────────────────────────────────────
    //

    /** @return the reversion parameter array. */
    public Array reversion() {
        return reversion_.params();
    }

    /** @return the volatility parameter array. */
    public Array volatility() {
        return sigma_.params();
    }

    /** @return the T-forward-measure horizon time used by the state process. */
    public double numeraireTime() {
        return ((GsrProcess) stateProcess_).getForwardMeasureTime();
    }

    /**
     * Sets the T-forward-measure horizon time. Per C++, this delegates to the GSR process which flushes its caches.
     */
    public void numeraireTime(final double T) {
        ((GsrProcess) stateProcess_).setForwardMeasureTime(T);
    }

    /** The reversions are fixed, only the volatilities are free. */
    public boolean[] FixedReversions() {
        final boolean[] res = new boolean[reversions_.size() + volatilities_.size()];
        Arrays.fill(res, 0, reversions_.size(), true);
        return res;
    }

    /** The volatilities are fixed, only the reversions are free. */
    public boolean[] FixedVolatilities() {
        final boolean[] res = new boolean[reversions_.size() + volatilities_.size()];
        Arrays.fill(res, reversions_.size(), res.length, true);
        return res;
    }

    /** Everything is fixed but one volatility. */
    public boolean[] MoveVolatility(final int i) {
        QL.require(i >= 0 && i < volatilities_.size(),
                "volatility with index " + i + " does not exist (0..." + (volatilities_.size() - 1) + ")");
        final boolean[] res = new boolean[reversions_.size() + volatilities_.size()];
        Arrays.fill(res, true);
        res[reversions_.size() + i] = false;
        return res;
    }

    /** Everything is fixed but one reversion. */
    public boolean[] MoveReversion(final int i) {
        QL.require(i >= 0 && i < reversions_.size(),
                "reversion with index " + i + " does not exist (0..." + (reversions_.size() - 1) + ")");
        final boolean[] res = new boolean[reversions_.size() + volatilities_.size()];
        Arrays.fill(res, true);
        res[i] = false;
        return res;
    }

    public void calibrateVolatilitiesIterative(final List< ? extends BlackCalibrationHelper > helpers,
            final OptimizationMethod method, final EndCriteria endCriteria) {
        calibrateVolatilitiesIterative(helpers, method, endCriteria, new NoConstraint());
    }

    public void calibrateVolatilitiesIterative(final List< ? extends BlackCalibrationHelper > helpers,
            final OptimizationMethod method, final EndCriteria endCriteria, final Constraint constraint) {
        calibrateVolatilitiesIterative(helpers, method, endCriteria, constraint, null);
    }

    /**
     * With fixed reversions, calibrates the volatilities one by one to the helpers. The volatility step dates should be
     * the fixing dates of the helpers, without the last one. The end criteria are those of the last calibration.
     */
    public void calibrateVolatilitiesIterative(final List< ? extends BlackCalibrationHelper > helpers,
            final OptimizationMethod method, final EndCriteria endCriteria, final Constraint constraint,
            final double[] weights) {
        for ( int i = 0; i < helpers.size(); i++ ) {
            calibrate(List.of(helpers.get(i)), method, endCriteria, constraint, weights, MoveVolatility(i));
        }
    }

    public void calibrateReversionsIterative(final List< ? extends BlackCalibrationHelper > helpers,
            final OptimizationMethod method, final EndCriteria endCriteria) {
        calibrateReversionsIterative(helpers, method, endCriteria, new NoConstraint());
    }

    public void calibrateReversionsIterative(final List< ? extends BlackCalibrationHelper > helpers,
            final OptimizationMethod method, final EndCriteria endCriteria, final Constraint constraint) {
        calibrateReversionsIterative(helpers, method, endCriteria, constraint, null);
    }

    /**
     * With fixed volatilities, calibrates the reversions one by one to the helpers. The step dates must be chosen
     * according to the maturities of the helpers.
     */
    public void calibrateReversionsIterative(final List< ? extends BlackCalibrationHelper > helpers,
            final OptimizationMethod method, final EndCriteria endCriteria, final Constraint constraint,
            final double[] weights) {
        for ( int i = 0; i < helpers.size(); i++ ) {
            calibrate(List.of(helpers.get(i)), method, endCriteria, constraint, weights, MoveReversion(i));
        }
    }
}
