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

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2014, 2015 Peter Caspers
 Copyright (C) 2026 Aaditya Panikath

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.experimental.volatility;

import org.jquantlib.QL;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.BackwardflatLinearInterpolation;
import org.jquantlib.math.interpolations.BilinearInterpolation;
import org.jquantlib.math.interpolations.FlatExtrapolator2D;
import org.jquantlib.math.interpolations.Interpolation2D;
import org.jquantlib.math.interpolations.LinearInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityCube;
import org.jquantlib.termstructures.volatilities.swaption.SwaptionVolatilityDiscrete;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.util.Observer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import static org.jquantlib.util.DataFormatters.number;
import static org.jquantlib.util.DataFormatters.rate;

/**
 * ZABR volatility cube for swaptions: C++ {@code XabrSwaptionVolatilityCube<SwaptionVolCubeZabrModel<Kernel>>} of
 * {@code ql/termstructures/volatility/swaption/zabrswaptionvolatilitycube.hpp}. The kernel, a template argument in C++,
 * is an argument of the constructor.
 *
 * <p>At each option date and swap tenor a {@link ZabrInterpolation} is calibrated to the at-the-money volatility plus
 * the volatility spreads. The five parameters alpha, beta, nu, rho and gamma, the forward, the two errors and the end
 * criteria are interpolated in option time and swap length, and a smile is a {@link ZabrSmileSection} with the
 * interpolated parameters. With {@code isAtmCalibrated} the volatilities at all dates and tenors of the at-the-money
 * structure are calibrated once more.
 *
 * <p>The type of the at-the-money volatilities is ignored, and a shift other than zero is refused when a smile is made.
 */
public class ZabrSwaptionVolatilityCube extends SwaptionVolatilityCube {

    private static final double DEFAULT_TOL = 100.0e-4;
    private static final double DEFAULT_TOL_VEGA = 15.0e-4;
    private static final int N_PARAMS = 5;
    private final List< List< Handle< Quote > > > parametersGuessQuotes_;

    //
    // configuration / inputs
    //
    private final boolean[] isParameterFixed_;
    private final boolean isAtmCalibrated_;
    private final EndCriteria endCriteria_;
    private final double maxErrorTolerance_;
    private final OptimizationMethod optMethod_;
    private final double errorAccept_;
    private final boolean useMaxError_;
    private final int maxGuesses_;
    private final boolean backwardFlat_;
    private final double cutoffStrike_;
    private final Kernel kernel_;
    /** The quotes hold their observers weakly. */
    private final Observer parametersGuessObserver_ = () -> {
        setParameterGuess();
        update();
    };
    private Cube parametersGuess_;

    //
    // mutable cube state (populated by performCalculations)
    //
    private Cube marketVolCube_;
    private Cube volCubeAtmCalibrated_;
    private Cube sparseParameters_;
    private Cube denseParameters_;
    private List< List< SmileSection > > sparseSmiles_;
    public ZabrSwaptionVolatilityCube(final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated) {
        this(atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                vegaWeightedSmileFit, parametersGuess, isParameterFixed, isAtmCalibrated,
                Kernel.SHORT_MATURITY_LOGNORMAL, null, Constants.NULL_REAL, null, Constants.NULL_REAL, false, 50, false,
                0.0001);
    }

    //
    // public constructors
    //

    public ZabrSwaptionVolatilityCube(final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated, final Kernel kernel) {
        this(atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                vegaWeightedSmileFit, parametersGuess, isParameterFixed, isAtmCalibrated, kernel, null,
                Constants.NULL_REAL, null, Constants.NULL_REAL, false, 50, false, 0.0001);
    }

    public ZabrSwaptionVolatilityCube(final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated, final Kernel kernel, final EndCriteria endCriteria,
            final double maxErrorTolerance, final OptimizationMethod optMethod, final double errorAccept,
            final boolean useMaxError, final int maxGuesses, final boolean backwardFlat, final double cutoffStrike) {
        super(atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                vegaWeightedSmileFit);

        this.parametersGuessQuotes_ = parametersGuess;
        this.isParameterFixed_ = isParameterFixed.clone();
        this.isAtmCalibrated_ = isAtmCalibrated;
        this.endCriteria_ = endCriteria;
        if ( !Double.isNaN(maxErrorTolerance) && maxErrorTolerance != Constants.NULL_REAL ) {
            this.maxErrorTolerance_ = maxErrorTolerance;
        } else if ( vegaWeightedSmileFit ) {
            this.maxErrorTolerance_ = DEFAULT_TOL_VEGA;
        } else {
            this.maxErrorTolerance_ = DEFAULT_TOL;
        }
        this.optMethod_ = optMethod;
        if ( !Double.isNaN(errorAccept) && errorAccept != Constants.NULL_REAL ) {
            this.errorAccept_ = errorAccept;
        } else {
            this.errorAccept_ = this.maxErrorTolerance_ / 5.0;
        }
        this.useMaxError_ = useMaxError;
        this.maxGuesses_ = maxGuesses;
        this.backwardFlat_ = backwardFlat;
        this.cutoffStrike_ = cutoffStrike;
        this.kernel_ = kernel;

        registerWithParametersGuess();
        setParameterGuess();
    }

    private static double[] mergeAndSort(final double[] a, final double[] b) {
        final java.util.TreeSet< Double > s = new java.util.TreeSet< Double >();
        for ( final double d : a )
            s.add(d);
        for ( final double d : b )
            s.add(d);
        final double[] out = new double[s.size()];
        int i = 0;
        for ( final double d : s ) {
            out[i++] = d;
        }
        return out;
    }

    //
    // observer wiring
    //

    private static < T > List< T > mergeAndSort(final List< T > a, final List< T > b, final Comparator< T > order) {
        final List< T > all = new ArrayList<>(a);
        all.addAll(b);
        all.sort(order);
        final List< T > unique = new ArrayList<>();
        for ( final T t : all ) {
            if ( unique.isEmpty() || !unique.get(unique.size() - 1).equals(t) ) {
                unique.add(t);
            }
        }
        return unique;
    }

    private static int compare(final Period a, final Period b) {
        return a.lt(b) ? -1 : b.lt(a) ? 1 : 0;
    }

    private static int lowerBound(final double[] a, final double v) {
        int lo = 0, hi = a.length;
        while ( lo < hi ) {
            final int m = (lo + hi) >>> 1;
            if ( a[m] < v ) {
                lo = m + 1;
            } else {
                hi = m;
            }
        }
        return lo;
    }

    private void registerWithParametersGuess() {
        for ( int i = 0; i < N_PARAMS; ++i ) {
            for ( int j = 0; j < nOptionTenors_; ++j ) {
                for ( int k = 0; k < nSwapTenors_; ++k ) {
                    final Handle< Quote > q = parametersGuessQuotes_.get(j * nSwapTenors_ + k).get(i);
                    if ( q != null ) {
                        q.addObserver(parametersGuessObserver_);
                    }
                }
            }
        }
    }

    private void setParameterGuess() {
        parametersGuess_ = new Cube(new ArrayList<>(optionDates_), new ArrayList<>(swapTenors_),
                Arrays.copyOf(optionTimes_, optionTimes_.length), Arrays.copyOf(swapLengths_, swapLengths_.length),
                N_PARAMS, backwardFlat_);
        for ( int i = 0; i < N_PARAMS; ++i ) {
            for ( int j = 0; j < nOptionTenors_; ++j ) {
                for ( int k = 0; k < nSwapTenors_; ++k ) {
                    parametersGuess_.setElement(i, j, k,
                            parametersGuessQuotes_.get(j * nSwapTenors_ + k).get(i).currentLink().value());
                }
            }
        }
        parametersGuess_.updateInterpolators();
    }

    //
    // ZABR calibration core
    //

    @Override
    protected void performCalculations() {
        super.performCalculations();

        marketVolCube_ = new Cube(new ArrayList<>(optionDates_), new ArrayList<>(swapTenors_),
                Arrays.copyOf(optionTimes_, optionTimes_.length), Arrays.copyOf(swapLengths_, swapLengths_.length),
                nStrikes_);
        for ( int j = 0; j < nOptionTenors_; ++j ) {
            for ( int k = 0; k < nSwapTenors_; ++k ) {
                final double atmForward = atmStrike(optionDates_.get(j), swapTenors_.get(k));
                final double atmVol = atmVol_.currentLink()
                        .volatility(optionDates_.get(j), swapTenors_.get(k), atmForward);
                for ( int i = 0; i < nStrikes_; ++i ) {
                    final double vol = atmVol + volSpreads_.get(j * nSwapTenors_ + k).get(i).currentLink().value();
                    marketVolCube_.setElement(i, j, k, vol);
                }
            }
        }
        marketVolCube_.updateInterpolators();

        sparseParameters_ = zabrCalibration(marketVolCube_);
        sparseParameters_.updateInterpolators();
        volCubeAtmCalibrated_ = new Cube(marketVolCube_);

        if ( isAtmCalibrated_ ) {
            fillVolatilityCube();
            denseParameters_ = zabrCalibration(volCubeAtmCalibrated_);
            denseParameters_.updateInterpolators();
        }
    }

    @Override
    protected SmileSection smileSectionImpl(final double optionTime, final double swapLength) {
        calculate();
        if ( isAtmCalibrated_ ) {
            return smileSection(optionTime, swapLength, denseParameters_);
        }
        return smileSection(optionTime, swapLength, sparseParameters_);
    }

    //
    // dense-cube fill
    //

    @Override
    protected SmileSection smileSectionImpl(final Date optionDate, final Period swapTenor) {
        calculate();
        final double optionTime = timeFromReference(optionDate);
        final double length = swapLength(swapTenor);
        return smileSectionImpl(optionTime, length);
    }

    private SmileSection smileSection(final double optionTime, final double swapLength, final Cube zabrParametersCube) {
        calculate();
        final double[] all = zabrParametersCube.value(optionTime, swapLength);
        final double forward = all[N_PARAMS];
        final double shift = atmVolShift(optionTime, swapLength);
        final double[] zabrParams = new double[N_PARAMS];
        System.arraycopy(all, 0, zabrParams, 0, N_PARAMS);
        if ( !Closeness.isClose(shift, 0.0) ) {
            throw new LibraryException("ZABR model does not support shifted volatilities; shift = " + number(shift)
                    + " was provided");
        }
        return new ZabrSmileSection(optionTime, forward, zabrParams, kernel_.toEvaluation());
    }

    private Cube zabrCalibration(final Cube marketVolCube) {
        final double[] optionTimes = marketVolCube.optionTimes();
        final double[] swapLengths = marketVolCube.swapLengths();
        final List< Date > optionDates = marketVolCube.optionDates();
        final List< Period > swapTenorsLocal = marketVolCube.swapTenors();

        final int nO = optionTimes.length;
        final int nS = swapLengths.length;

        final Matrix alphas = new Matrix(nO, nS);
        final Matrix betas = new Matrix(nO, nS);
        final Matrix nus = new Matrix(nO, nS);
        final Matrix rhos = new Matrix(nO, nS);
        final Matrix gammas = new Matrix(nO, nS);
        final Matrix forwards = new Matrix(nO, nS);
        final Matrix errors = new Matrix(nO, nS);
        final Matrix maxErrors = new Matrix(nO, nS);
        final Matrix endCriteriaM = new Matrix(nO, nS);

        final Matrix[] tmpMarketVolCube = marketVolCube.points();

        for ( int j = 0; j < nO; ++j ) {
            for ( int k = 0; k < nS; ++k ) {
                final double atmForward = atmStrike(optionDates.get(j), swapTenorsLocal.get(k));
                final ZabrInterpolation zabr = calibrate(tmpMarketVolCube, optionTimes, swapLengths, j, k, atmForward);
                final double rmsError = zabr.rmsError();
                final double maxError = zabr.maxError();
                alphas.set(j, k, zabr.alpha());
                betas.set(j, k, zabr.beta());
                nus.set(j, k, zabr.nu());
                rhos.set(j, k, zabr.rho());
                gammas.set(j, k, zabr.gamma());
                forwards.set(j, k, atmForward);
                errors.set(j, k, rmsError);
                maxErrors.set(j, k, maxError);
                endCriteriaM.set(j, k, zabr.endCriteria().ordinal());

                if ( zabr.endCriteria() == EndCriteria.Type.MaxIterations ) {
                    throw new LibraryException("global swaptions calibration failed: MaxIterations reached: \n"
                            + failure(optionDates.get(j), swapTenorsLocal.get(k), zabr));
                }
                if ( !((useMaxError_ ? maxError : rmsError) < maxErrorTolerance_) ) {
                    throw new LibraryException("global swaptions calibration failed: error tolerance exceeded: \nusing "
                            + (useMaxError_ ? "maxError" : "rmsError") + " tolerance " + number(maxErrorTolerance_)
                            + ", \n" + failure(optionDates.get(j), swapTenorsLocal.get(k), zabr));
                }
            }
        }

        final Cube cube = new Cube(optionDates, swapTenorsLocal, optionTimes, swapLengths, N_PARAMS + 4,
                backwardFlat_);
        cube.setLayer(0, alphas);
        cube.setLayer(1, betas);
        cube.setLayer(2, nus);
        cube.setLayer(3, rhos);
        cube.setLayer(4, gammas);
        cube.setLayer(N_PARAMS, forwards);
        cube.setLayer(N_PARAMS + 1, errors);
        cube.setLayer(N_PARAMS + 2, maxErrors);
        cube.setLayer(N_PARAMS + 3, endCriteriaM);
        return cube;
    }

    private static String failure(final Date optionDate, final Period swapTenor, final ZabrInterpolation zabr) {
        return "option maturity = " + optionDate + ", \nswap tenor = " + swapTenor + ", \nrms error = "
                + rate(zabr.rmsError()) + ", \nmax error = " + rate(zabr.maxError()) + ", \n   alpha = "
                + number(zabr.alpha()) + "\n   beta = " + number(zabr.beta()) + "\n   nu = " + number(zabr.nu())
                + "\n   rho = " + number(zabr.rho()) + "\n   gamma = " + toString(zabr.gamma()) + "\n";
    }

    /** As C++ {@code std::to_string}: six decimals. */
    private static String toString(final double x) {
        return String.format(Locale.ROOT, "%f", x);
    }

    /** The interpolation of the smile at option date {@code j} and swap tenor {@code k}, calibrated. */
    private ZabrInterpolation calibrate(final Matrix[] marketVols, final double[] optionTimes,
            final double[] swapLengths, final int j, final int k, final double atmForward) {
        final double shift = atmVolShift(optionTimes[j], swapLengths[k]);
        final double[] strikes = new double[nStrikes_];
        final double[] vols = new double[nStrikes_];
        int n = 0;
        for ( int i = 0; i < nStrikes_; ++i ) {
            final double strike = atmForward + strikeSpreads_.get(i);
            if ( strike + shift >= cutoffStrike_ ) {
                strikes[n] = strike;
                vols[n++] = marketVols[i].get(j, k);
            }
        }
        final double[] guess = parametersGuess_.value(optionTimes[j], swapLengths[k]);
        if ( !(isParameterFixed_.length >= N_PARAMS) ) {
            throw new LibraryException("ZABR model requires " + N_PARAMS + " fixed flags, but "
                    + isParameterFixed_.length + " provided");
        }
        final ZabrInterpolation zabr = new ZabrInterpolation(new Array(strikes, n), new Array(vols, n), optionTimes[j],
                atmForward, guess[0], guess[1], guess[2], guess[3], guess[4], isParameterFixed_[0],
                isParameterFixed_[1], isParameterFixed_[2], isParameterFixed_[3], isParameterFixed_[4],
                vegaWeightedSmileFit_, endCriteria_, optMethod_, errorAccept_, useMaxError_, maxGuesses_,
                kernel_.toEvaluation());
        zabr.update();
        return zabr;
    }

    private void calibrateSection(final Cube marketVolCube, final Cube parametersCube, final Period swapTenor) {
        final double[] optionTimes = marketVolCube.optionTimes();
        final double[] swapLengths = marketVolCube.swapLengths();
        final List< Date > optionDates = marketVolCube.optionDates();
        final int k = marketVolCube.swapTenors().indexOf(swapTenor);
        QL.require(k >= 0, "swap tenor not found");
        for ( int j = 0; j < optionTimes.length; ++j ) {
            final double atmForward = atmStrike(optionDates.get(j), swapTenor);
            final ZabrInterpolation zabr = calibrate(marketVolCube.points(), optionTimes, swapLengths, j, k, atmForward);
            final String section = "section calibration failed: option tenor " + optionDates.get(j) + ", swap tenor "
                    + swapTenor;
            final String parameters = ", alpha " + number(zabr.alpha()) + ", beta " + number(zabr.beta()) + ", nu "
                    + number(zabr.nu()) + ", rho " + number(zabr.rho()) + ", gamma " + toString(zabr.gamma());
            final String maxError = "max error " + number(zabr.maxError());
            final String error = "error " + number(zabr.rmsError());
            if ( zabr.endCriteria() == EndCriteria.Type.MaxIterations ) {
                throw new LibraryException(section + ": max iteration (" + endCriteria_.getMaxIterations() + ")"
                        + parameters + ", " + maxError + ", " + error);
            }
            if ( !((useMaxError_ ? zabr.maxError() : zabr.rmsError()) < maxErrorTolerance_) ) {
                throw new LibraryException(section + ": " + (useMaxError_ ? maxError : error) + parameters + ", "
                        + (useMaxError_ ? error : maxError));
            }
            parametersCube.setPoint(optionDates.get(j), swapTenor, optionTimes[j], swapLengths[k],
                    new double[] { zabr.alpha(), zabr.beta(), zabr.nu(), zabr.rho(), zabr.gamma(), atmForward,
                            zabr.rmsError(), zabr.maxError(), zabr.endCriteria().ordinal() });
            parametersCube.updateInterpolators();
        }
    }

    /** Calibrates the smiles of one swap tenor again with this guess of beta. */
    public void recalibration(final double beta, final Period swapTenor) {
        final double[] betas = new double[nOptionTenors_];
        Arrays.fill(betas, beta);
        recalibration(betas, swapTenor);
    }

    /** Calibrates the smiles of one swap tenor again with a guess of beta for each option tenor. */
    public void recalibration(final double[] beta, final Period swapTenor) {
        if ( !(beta.length == nOptionTenors_) ) {
            throw new LibraryException("beta size (" + beta.length + ") must be equal to number of option tenors ("
                    + nOptionTenors_ + ")");
        }
        final int k = marketVolCube_ == null ? -1 : marketVolCube_.swapTenors().indexOf(swapTenor);
        if ( !(k >= 0) ) {
            throw new LibraryException("swap tenor (" + swapTenor + ") not found");
        }
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            parametersGuess_.setElement(1, i, k, beta[i]);
        }
        parametersGuess_.updateInterpolators();
        calibrateSection(marketVolCube_, sparseParameters_, swapTenor);

        volCubeAtmCalibrated_ = new Cube(marketVolCube_);
        if ( isAtmCalibrated_ ) {
            fillVolatilityCube();
            calibrateSection(volCubeAtmCalibrated_, denseParameters_, swapTenor);
        }
        notifyObservers();
    }

    /** As above with the guess of beta interpolated between these option tenors and flat outside. */
    public void recalibration(final List< Period > swapLengths, final double[] beta, final Period swapTenor) {
        if ( !(beta.length == swapLengths.size()) ) {
            throw new LibraryException("beta size (" + beta.length + ") must be equal to number of swap lengths ("
                    + swapLengths.size() + ")");
        }
        final double[] betaTimes = new double[beta.length];
        for ( int i = 0; i < beta.length; ++i ) {
            betaTimes[i] = timeFromReference(optionDateFromTenor(swapLengths.get(i)));
        }
        final LinearInterpolation betaInterpolation = new LinearInterpolation(new Array(betaTimes), new Array(beta));
        final double[] times = optionTimes();
        final double[] cubeBeta = new double[times.length];
        for ( int i = 0; i < times.length; ++i ) {
            // flat extrapolation ensures admissible values
            cubeBeta[i] = betaInterpolation.op(
                    Math.min(Math.max(times[i], betaTimes[0]), betaTimes[betaTimes.length - 1]));
        }
        recalibration(cubeBeta, swapTenor);
    }

    public void updateAfterRecalibration() {
        volCubeAtmCalibrated_ = new Cube(marketVolCube_);
        if ( isAtmCalibrated_ ) {
            fillVolatilityCube();
            denseParameters_ = zabrCalibration(volCubeAtmCalibrated_);
            denseParameters_.updateInterpolators();
        }
        notifyObservers();
    }

    private double atmVolShift(final double optionTime, final double swapLen) {
        return atmVol_.currentLink().shift(optionTime, swapLen);
    }

    private void fillVolatilityCube() {
        final SwaptionVolatilityStructure atmRaw = atmVol_.currentLink();
        if (!(atmRaw instanceof SwaptionVolatilityDiscrete atmDisc)) {
            volCubeAtmCalibrated_.updateInterpolators();
            return;
        }

        final double[] atmOptionTimes = mergeAndSort(atmDisc.optionTimes(), volCubeAtmCalibrated_.optionTimes());
        final double[] atmSwapLengths = mergeAndSort(atmDisc.swapLengths(), volCubeAtmCalibrated_.swapLengths());
        final List< Date > atmOptionDates = mergeAndSort(atmDisc.optionDates(),
                volCubeAtmCalibrated_.optionDates(), Comparator.naturalOrder());
        final List< Period > atmSwapTenors = mergeAndSort(atmDisc.swapTenors(),
                volCubeAtmCalibrated_.swapTenors(), ZabrSwaptionVolatilityCube::compare);

        createSparseSmiles();

        final double[] optionTimes = volCubeAtmCalibrated_.optionTimes();
        final double[] swapLengths = volCubeAtmCalibrated_.swapLengths();

        for ( int j = 0; j < atmOptionTimes.length; ++j ) {
            for ( int k = 0; k < atmSwapLengths.length; ++k ) {
                final boolean expandOptionTimes = Arrays.binarySearch(optionTimes, atmOptionTimes[j]) < 0;
                final boolean expandSwapLengths = Arrays.binarySearch(swapLengths, atmSwapLengths[k]) < 0;
                if ( expandOptionTimes || expandSwapLengths ) {
                    final double atmForward = atmStrike(atmOptionDates.get(j), atmSwapTenors.get(k));
                    final double atmVol = atmVol_.currentLink()
                            .volatility(atmOptionDates.get(j), atmSwapTenors.get(k), atmForward);
                    final double[] spreadVols = spreadVolInterpolation(atmOptionDates.get(j), atmSwapTenors.get(k));
                    final double[] volAtmCalibrated = new double[nStrikes_];
                    for ( int i = 0; i < nStrikes_; ++i ) {
                        volAtmCalibrated[i] = atmVol + spreadVols[i];
                    }
                    volCubeAtmCalibrated_.setPoint(atmOptionDates.get(j), atmSwapTenors.get(k), atmOptionTimes[j],
                            atmSwapLengths[k], volAtmCalibrated);
                }
            }
        }
        volCubeAtmCalibrated_.updateInterpolators();
    }

    private void createSparseSmiles() {
        final double[] optionTimes = sparseParameters_.optionTimes();
        final double[] swapLengths = sparseParameters_.swapLengths();
        sparseSmiles_ = new ArrayList<>(optionTimes.length);
        for ( int i = 0; i < optionTimes.length; ++i ) {
            final List< SmileSection > row = new ArrayList<>(swapLengths.length);
            for ( int k = 0; k < swapLengths.length; ++k ) {
                row.add(smileSection(optionTimes[i], swapLengths[k], sparseParameters_));
            }
            sparseSmiles_.add(row);
        }
    }

    private double[] spreadVolInterpolation(final Date atmOptionDate, final Period atmSwapTenor) {
        final double atmOptionTime = timeFromReference(atmOptionDate);
        final double atmTimeLength = swapLength(atmSwapTenor);

        final double[] optionTimes = sparseParameters_.optionTimes();
        final double[] swapLengths = sparseParameters_.swapLengths();
        final List< Date > optionDates = sparseParameters_.optionDates();
        final List< Period > swapTenorsLocal = sparseParameters_.swapTenors();

        int optionTimesPreviousIndex = lowerBound(optionTimes, atmOptionTime);
        if ( optionTimesPreviousIndex > 0 ) {
            optionTimesPreviousIndex--;
        }
        int swapLengthsPreviousIndex = lowerBound(swapLengths, atmTimeLength);
        if ( swapLengthsPreviousIndex > 0 ) {
            swapLengthsPreviousIndex--;
        }

        QL.require(optionTimesPreviousIndex + 1 < sparseSmiles_.size(),
                "optionTimesPreviousIndex+1 >= sparseSmiles_.size()");
        QL.require(swapLengthsPreviousIndex + 1 < sparseSmiles_.get(0).size(),
                "swapLengthsPreviousIndex+1 >= sparseSmiles_[0].size()");

        final SmileSection[][] smiles = new SmileSection[2][2];
        smiles[0][0] = sparseSmiles_.get(optionTimesPreviousIndex).get(swapLengthsPreviousIndex);
        smiles[0][1] = sparseSmiles_.get(optionTimesPreviousIndex).get(swapLengthsPreviousIndex + 1);
        smiles[1][0] = sparseSmiles_.get(optionTimesPreviousIndex + 1).get(swapLengthsPreviousIndex);
        smiles[1][1] = sparseSmiles_.get(optionTimesPreviousIndex + 1).get(swapLengthsPreviousIndex + 1);

        final double[] optionsNodes = { optionTimes[optionTimesPreviousIndex],
                optionTimes[optionTimesPreviousIndex + 1] };
        final List< Date > optionsDateNodes = Arrays.asList(optionDates.get(optionTimesPreviousIndex),
                optionDates.get(optionTimesPreviousIndex + 1));
        final double[] swapLengthsNodes = { swapLengths[swapLengthsPreviousIndex],
                swapLengths[swapLengthsPreviousIndex + 1] };
        final List< Period > swapTenorNodes = Arrays.asList(swapTenorsLocal.get(swapLengthsPreviousIndex),
                swapTenorsLocal.get(swapLengthsPreviousIndex + 1));

        final double atmForward = atmStrike(atmOptionDate, atmSwapTenor);
        final double shift = atmVolShift(atmOptionTime, atmTimeLength);

        final Matrix atmForwards = new Matrix(2, 2);
        final Matrix atmShifts = new Matrix(2, 2);
        final Matrix atmVols = new Matrix(2, 2);
        for ( int i = 0; i < 2; ++i ) {
            for ( int j = 0; j < 2; ++j ) {
                atmForwards.set(i, j, atmStrike(optionsDateNodes.get(i), swapTenorNodes.get(j)));
                atmShifts.set(i, j, atmVolShift(optionsNodes[i], swapLengthsNodes[j]));
                atmVols.set(i, j, atmVol_.currentLink()
                        .volatility(optionsDateNodes.get(i), swapTenorNodes.get(j), atmForwards.get(i, j)));
            }
        }

        final double[] result = new double[nStrikes_];
        for ( int kk = 0; kk < nStrikes_; ++kk ) {
            final double strike = Math.max(atmForward + strikeSpreads_.get(kk), cutoffStrike_ - shift);
            final double moneyness = (atmForward + shift) / (strike + shift);

            final Matrix spreadVols = new Matrix(2, 2);
            for ( int i = 0; i < 2; ++i ) {
                for ( int j = 0; j < 2; ++j ) {
                    final double s = (atmForwards.get(i, j) + atmShifts.get(i, j)) / moneyness - atmShifts.get(i, j);
                    spreadVols.set(i, j, smiles[i][j].volatility(s) - atmVols.get(i, j));
                }
            }

            final Cube local = new Cube(optionsDateNodes, swapTenorNodes, optionsNodes, swapLengthsNodes, 1);
            local.setLayer(0, spreadVols);
            local.updateInterpolators();
            result[kk] = local.value(atmOptionTime, atmTimeLength)[0];
        }
        return result;
    }

    @Override
    protected int requiredNumberOfStrikes() {
        return 1;
    }

    //
    // Inspectors
    //

    public Matrix sparseSabrParameters() {
        calculate();
        return sparseParameters_.browse();
    }

    public Matrix denseSabrParameters() {
        calculate();
        return denseParameters_.browse();
    }

    public Matrix marketVolCube() {
        calculate();
        return marketVolCube_.browse();
    }

    public Matrix volCubeAtmCalibrated() {
        calculate();
        return volCubeAtmCalibrated_.browse();
    }

    /**
     * Selects the ZABR pricing kernel — mirrors the C++ template kernel parameter (zabrswaptionvolatilitycube.hpp
     * {@code Kernel} template argument). Maps 1-1 to {@link ZabrSmileSection.Evaluation}.
     */
    public enum Kernel {
        SHORT_MATURITY_LOGNORMAL, SHORT_MATURITY_NORMAL, LOCAL_VOLATILITY, FULL_FD;

        ZabrSmileSection.Evaluation toEvaluation() {
            return switch (this) {
                case SHORT_MATURITY_LOGNORMAL -> ZabrSmileSection.Evaluation.ShortMaturityLognormal;
                case SHORT_MATURITY_NORMAL -> ZabrSmileSection.Evaluation.ShortMaturityNormal;
                case LOCAL_VOLATILITY -> ZabrSmileSection.Evaluation.LocalVolatility;
                case FULL_FD -> ZabrSmileSection.Evaluation.FullFd;
                default -> throw new IllegalStateException("unknown kernel");
            };
        }
    }

    //=========================================================================
    //  Inner class: Cube — mirror of C++ XabrSwaptionVolatilityCube::Cube
    //=========================================================================

    private static final class Cube {
        private final int nLayers_;
        private final Interpolation2D[] interpolators_;
        private final boolean backwardFlat_;
        private double[] optionTimes_;
        private double[] swapLengths_;
        private final List< Date > optionDates_;
        private final List< Period > swapTenors_;
        private Matrix[] points_;

        Cube(final List< Date > optionDates, final List< Period > swapTenors, final double[] optionTimes,
                final double[] swapLengths, final int nLayers) {
            this(optionDates, swapTenors, optionTimes, swapLengths, nLayers, false);
        }

        Cube(final List< Date > optionDates, final List< Period > swapTenors, final double[] optionTimes,
                final double[] swapLengths, final int nLayers, final boolean backwardFlat) {
            QL.require(optionTimes.length > 1, "Cube: optionTimes.size()<2");
            QL.require(swapLengths.length > 1, "Cube: swapLengths.size()<2");
            QL.require(optionTimes.length == optionDates.size(), "Cube: optionTimes/optionDates mismatch");
            QL.require(swapTenors.size() == swapLengths.length, "Cube: swapTenors/swapLengths mismatch");

            this.optionTimes_ = Arrays.copyOf(optionTimes, optionTimes.length);
            this.swapLengths_ = Arrays.copyOf(swapLengths, swapLengths.length);
            this.optionDates_ = new ArrayList<>(optionDates);
            this.swapTenors_ = new ArrayList<>(swapTenors);
            this.nLayers_ = nLayers;
            this.backwardFlat_ = backwardFlat;
            this.points_ = new Matrix[nLayers_];
            for ( int k = 0; k < nLayers_; ++k ) {
                points_[k] = new Matrix(optionTimes_.length, swapLengths_.length);
            }
            this.interpolators_ = new Interpolation2D[nLayers_];
            buildInterpolators();
        }

        Cube(final Cube o) {
            this.optionTimes_ = Arrays.copyOf(o.optionTimes_, o.optionTimes_.length);
            this.swapLengths_ = Arrays.copyOf(o.swapLengths_, o.swapLengths_.length);
            this.optionDates_ = new ArrayList<>(o.optionDates_);
            this.swapTenors_ = new ArrayList<>(o.swapTenors_);
            this.nLayers_ = o.nLayers_;
            this.backwardFlat_ = o.backwardFlat_;
            this.points_ = new Matrix[nLayers_];
            for ( int k = 0; k < nLayers_; ++k ) {
                this.points_[k] = new Matrix(o.points_[k]);
            }
            this.interpolators_ = new Interpolation2D[nLayers_];
            buildInterpolators();
        }

        void setElement(final int layer, final int row, final int col, final double x) {
            QL.require(layer < nLayers_, "Cube.setElement: bad layer");
            QL.require(row < optionTimes_.length, "Cube.setElement: bad row");
            QL.require(col < swapLengths_.length, "Cube.setElement: bad col");
            points_[layer].set(row, col, x);
        }

        void setLayer(final int i, final Matrix x) {
            QL.require(i < nLayers_, "Cube.setLayer: bad layer index");
            QL.require(x.rows() == optionTimes_.length, "Cube.setLayer: rows");
            QL.require(x.columns() == swapLengths_.length, "Cube.setLayer: cols");
            points_[i] = new Matrix(x);
        }

        void setPoints(final Matrix[] x) {
            QL.require(x.length == nLayers_, "Cube.setPoints: layer count");
            QL.require(x[0].rows() == optionTimes_.length, "Cube.setPoints: rows");
            QL.require(x[0].columns() == swapLengths_.length, "Cube.setPoints: cols");
            points_ = x;
        }

        void setPoint(final Date optionDate, final Period swapTenor, final double optionTime,
                final double swapLengthVal, final double[] point) {
            final int otIdx = lowerBound(optionTimes_, optionTime);
            final int slIdx = lowerBound(swapLengths_, swapLengthVal);
            final boolean expandOpt = otIdx >= optionTimes_.length || optionTimes_[otIdx] != optionTime;
            final boolean expandSwap = slIdx >= swapLengths_.length || swapLengths_[slIdx] != swapLengthVal;

            if ( expandOpt || expandSwap ) {
                expandLayers(otIdx, expandOpt, slIdx, expandSwap);
            }
            for ( int k = 0; k < nLayers_; ++k ) {
                points_[k].set(otIdx, slIdx, point[k]);
            }
            optionTimes_[otIdx] = optionTime;
            swapLengths_[slIdx] = swapLengthVal;
            optionDates_.set(otIdx, optionDate);
            swapTenors_.set(slIdx, swapTenor);
        }

        private void expandLayers(final int i, final boolean expandOpt, final int j, final boolean expandSwap) {
            if ( expandOpt ) {
                final double[] o = new double[optionTimes_.length + 1];
                System.arraycopy(optionTimes_, 0, o, 0, i);
                o[i] = 0.0;
                System.arraycopy(optionTimes_, i, o, i + 1, optionTimes_.length - i);
                optionTimes_ = o;
                optionDates_.add(i, new Date());
            }
            if ( expandSwap ) {
                final double[] s = new double[swapLengths_.length + 1];
                System.arraycopy(swapLengths_, 0, s, 0, j);
                s[j] = 0.0;
                System.arraycopy(swapLengths_, j, s, j + 1, swapLengths_.length - j);
                swapLengths_ = s;
                swapTenors_.add(j, new Period());
            }
            final Matrix[] np = new Matrix[nLayers_];
            for ( int k = 0; k < nLayers_; ++k ) {
                np[k] = new Matrix(optionTimes_.length, swapLengths_.length);
                for ( int u = 0; u < points_[k].rows(); ++u ) {
                    final int newU = (u >= i && expandOpt) ? u + 1 : u;
                    for ( int v = 0; v < points_[k].columns(); ++v ) {
                        final int newV = (v >= j && expandSwap) ? v + 1 : v;
                        np[k].set(newU, newV, points_[k].get(u, v));
                    }
                }
            }
            setPoints(np);
        }

        Matrix[] points() {
            return points_;
        }

        double[] optionTimes() {
            return optionTimes_;
        }

        double[] swapLengths() {
            return swapLengths_;
        }

        List< Date > optionDates() {
            return optionDates_;
        }

        List< Period > swapTenors() {
            return swapTenors_;
        }

        double[] value(final double optionTime, final double swapLen) {
            final double[] out = new double[nLayers_];
            for ( int k = 0; k < nLayers_; ++k ) {
                out[k] = interpolators_[k].op(optionTime, swapLen, true);
            }
            return out;
        }

        void updateInterpolators() {
            buildInterpolators();
        }

        private void buildInterpolators() {
            final Array swapAxis = new Array(swapLengths_);
            final Array optAxis = new Array(optionTimes_);
            for ( int k = 0; k < nLayers_; ++k ) {
                final Interpolation2D interpolation = k < N_PARAMS && backwardFlat_
                        ? new BackwardflatLinearInterpolation(optAxis, swapAxis, points_[k].transpose())
                        : new BilinearInterpolation(optAxis, swapAxis, points_[k].transpose());
                interpolation.enableExtrapolation();
                final FlatExtrapolator2D fx = new FlatExtrapolator2D(interpolation);
                fx.enableExtrapolation();
                interpolators_[k] = fx;
            }
        }

        Matrix browse() {
            final Matrix r = new Matrix(swapLengths_.length * optionTimes_.length, nLayers_ + 2);
            for ( int i = 0; i < swapLengths_.length; ++i ) {
                for ( int j = 0; j < optionTimes_.length; ++j ) {
                    r.set(i * optionTimes_.length + j, 0, swapLengths_[i]);
                    r.set(i * optionTimes_.length + j, 1, optionTimes_[j]);
                    for ( int k = 0; k < nLayers_; ++k ) {
                        r.set(i * optionTimes_.length + j, 2 + k, points_[k].get(j, i));
                    }
                }
            }
            return r;
        }
    }
}
