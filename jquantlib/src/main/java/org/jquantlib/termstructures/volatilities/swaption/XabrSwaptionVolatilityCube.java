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
 Copyright (C) 2006, 2007 Giorgio Facchinetti
 Copyright (C) 2014, 2015 Peter Caspers
 Copyright (C) 2023 Ignacio Anguita
 Copyright (C) 2026 Aaditya Panikath

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
 */
package org.jquantlib.termstructures.volatilities.swaption;

import static org.jquantlib.util.DataFormatters.number;
import static org.jquantlib.util.DataFormatters.rate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import org.jquantlib.QL;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.CppMath;
import org.jquantlib.math.interpolations.BackwardflatLinearInterpolation;
import org.jquantlib.math.interpolations.BilinearInterpolation;
import org.jquantlib.math.interpolations.FlatExtrapolator2D;
import org.jquantlib.math.interpolations.Interpolation2D;
import org.jquantlib.math.interpolations.LinearInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.util.Observer;

/**
 * Swaption volatility cube with a smile model of the SABR family, fitted at every node of option and swap tenor. The
 * parameters of the fits, not their volatilities, are interpolated between the nodes. If the cube is calibrated at the
 * money, the nodes of the surface at the money get smiles too, from the spreads around them, and the model is fitted
 * again on all of them.
 * <p>
 * C++ has a template with a class of traits for the model. Here a subclass says how many parameters its model has, how
 * it is fitted and which smile section it gives.
 */
public abstract class XabrSwaptionVolatilityCube extends SwaptionVolatilityCube {

    private static final double TOLERANCE = 100.0e-4;
    private static final double VEGA_WEIGHTED_TOLERANCE = 15.0e-4;
    /** What the interpolations of the smiles do when they get no end criteria. */
    private static final int DEFAULT_MAX_ITERATIONS = 60000;

    /** The fit at one node; {@code gamma} is used only by models with a fifth parameter. */
    public record SmileCalibrationResult(double alpha, double beta, double nu, double rho, double gamma,
            double rmsError, double maxError, int endCriteriaOrdinal) {

        public SmileCalibrationResult(final double alpha, final double beta, final double nu, final double rho,
                final double rmsError, final double maxError, final int endCriteriaOrdinal) {
            this(alpha, beta, nu, rho, 0.0, rmsError, maxError, endCriteriaOrdinal);
        }
    }

    private final int nParams_;
    private final List< List< Handle< Quote > > > parametersGuessQuotes_;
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
    private final VolatilityType volatilityType_;

    private Cube marketVolCube_;
    private Cube volCubeAtmCalibrated_;
    private Cube sparseParameters_;
    private Cube denseParameters_;
    private List< List< SmileSection > > sparseSmiles_;
    /** Read from the quotes only when one of them changes: a recalibration sets another beta. */
    private Cube parametersGuess_;
    /** Not this cube itself, which observes other things too; in a field because quotes hold it weakly. */
    private final Observer guessObserver_ = this::updateGuess;

    /**
     * @param nParams           number of parameters of the model: alpha, beta, nu, rho and for some models gamma
     * @param parametersGuess   for every option tenor and in it every swap tenor, a guess for each parameter
     * @param endCriteria       null for the default of the fit
     * @param maxErrorTolerance NULL_REAL for the default: 1%, or 0.15% if the smiles are weighted with the vega
     * @param optMethod         null for the default of the fit
     * @param errorAccept       NULL_REAL for one fifth of the tolerance
     * @param backwardFlat      the parameters are backward flat in the option time instead of linear
     */
    protected XabrSwaptionVolatilityCube(final int nParams, final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated, final EndCriteria endCriteria, final double maxErrorTolerance,
            final OptimizationMethod optMethod, final double errorAccept, final boolean useMaxError,
            final int maxGuesses, final boolean backwardFlat, final double cutoffStrike) {
        super(atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                vegaWeightedSmileFit);
        this.nParams_ = nParams;
        this.parametersGuessQuotes_ = parametersGuess;
        this.isParameterFixed_ = isParameterFixed.clone();
        this.isAtmCalibrated_ = isAtmCalibrated;
        this.endCriteria_ = endCriteria;
        if ( maxErrorTolerance != Constants.NULL_REAL ) {
            this.maxErrorTolerance_ = maxErrorTolerance;
        } else {
            this.maxErrorTolerance_ = vegaWeightedSmileFit ? VEGA_WEIGHTED_TOLERANCE : TOLERANCE;
        }
        this.optMethod_ = optMethod;
        this.errorAccept_ = errorAccept != Constants.NULL_REAL ? errorAccept : maxErrorTolerance_ / 5.0;
        this.useMaxError_ = useMaxError;
        this.maxGuesses_ = maxGuesses;
        this.backwardFlat_ = backwardFlat;
        this.cutoffStrike_ = cutoffStrike;
        this.volatilityType_ = atmVolStructure.currentLink().volatilityType();

        QL.require(parametersGuess.size() >= nOptionTenors_ * nSwapTenors_, "not enough rows of parameter guesses");
        for ( int row = 0; row < nOptionTenors_ * nSwapTenors_; ++row ) {
            QL.require(parametersGuess.get(row).size() >= nParams, "not enough parameter guesses in a row");
            for ( int i = 0; i < nParams; ++i ) {
                parametersGuess.get(row).get(i).addObserver(guessObserver_);
            }
        }
        setParameterGuess();
    }

    //
    // the model
    //

    /**
     * Fits the model to the smile of one node.
     *
     * @param guess one value for each parameter
     * @param shift of the volatilities at the money
     */
    protected abstract SmileCalibrationResult calibrateCell(final Array strikes, final Array vols, final double t,
            final double forward, final double[] guess, final double shift);

    protected abstract SmileSection buildSmileSection(final double optionTime, final double forward,
            final double[] params, final double shift);

    protected boolean[] isParameterFixed() {
        return isParameterFixed_;
    }

    protected EndCriteria endCriteria() {
        return endCriteria_;
    }

    protected OptimizationMethod optMethod() {
        return optMethod_;
    }

    protected double errorAccept() {
        return errorAccept_;
    }

    protected boolean useMaxError() {
        return useMaxError_;
    }

    protected int maxGuesses() {
        return maxGuesses_;
    }

    //
    // calculations
    //

    private void updateGuess() {
        setParameterGuess();
        update();
    }

    private void setParameterGuess() {
        parametersGuess_ = new Cube(optionDates_, swapTenors_, optionTimes_, swapLengths_, nParams_, backwardFlat_);
        for ( int i = 0; i < nParams_; ++i ) {
            for ( int j = 0; j < nOptionTenors_; ++j ) {
                for ( int k = 0; k < nSwapTenors_; ++k ) {
                    parametersGuess_.setElement(i, j, k,
                            parametersGuessQuotes_.get(j * nSwapTenors_ + k).get(i).currentLink().value());
                }
            }
        }
        parametersGuess_.updateInterpolators();
    }

    @Override
    protected void performCalculations() {
        super.performCalculations();

        marketVolCube_ = new Cube(optionDates_, swapTenors_, optionTimes_, swapLengths_, nStrikes_, false);
        for ( int j = 0; j < nOptionTenors_; ++j ) {
            for ( int k = 0; k < nSwapTenors_; ++k ) {
                final double atmVol = atmVolatility(optionDates_.get(j), swapTenors_.get(k),
                        atmStrike(optionDates_.get(j), swapTenors_.get(k)));
                for ( int i = 0; i < nStrikes_; ++i ) {
                    marketVolCube_.setElement(i, j, k,
                            atmVol + volSpreads_.get(j * nSwapTenors_ + k).get(i).currentLink().value());
                }
            }
        }
        marketVolCube_.updateInterpolators();

        sparseParameters_ = sabrCalibration(marketVolCube_);
        volCubeAtmCalibrated_ = new Cube(marketVolCube_);
        if ( isAtmCalibrated_ ) {
            fillVolatilityCube();
            denseParameters_ = sabrCalibration(volCubeAtmCalibrated_);
        }
    }

    public void updateAfterRecalibration() {
        volCubeAtmCalibrated_ = new Cube(marketVolCube_);
        if ( isAtmCalibrated_ ) {
            fillVolatilityCube();
            denseParameters_ = sabrCalibration(volCubeAtmCalibrated_);
        }
        notifyObservers();
    }

    private double atmVolatility(final Date optionDate, final Period swapTenor, final double strike) {
        return atmVol_.currentLink().volatility(optionDate, swapTenor, strike);
    }

    private double atmShift(final double optionTime, final double swapLength) {
        return atmVol_.currentLink().shift(optionTime, swapLength);
    }

    private SmileCalibrationResult calibrate(final Cube marketVolCube, final int j, final int k,
            final double atmForward) {
        final double optionTime = marketVolCube.optionTimes[j];
        final double swapLength = marketVolCube.swapLengths[k];
        final double shift = atmShift(optionTime, swapLength);
        final double[] strikes = new double[nStrikes_];
        final double[] volatilities = new double[nStrikes_];
        int n = 0;
        for ( int i = 0; i < nStrikes_; ++i ) {
            final double strike = atmForward + strikeSpreads_.get(i);
            if ( strike + shift >= cutoffStrike_ ) {
                strikes[n] = strike;
                volatilities[n++] = marketVolCube.points[i].get(j, k);
            }
        }
        return calibrateCell(new Array(Arrays.copyOf(strikes, n)), new Array(Arrays.copyOf(volatilities, n)),
                optionTime, atmForward, parametersGuess_.values(optionTime, swapLength), shift);
    }

    /** The parameters of the model, then the forward, both errors and how the fit ended. */
    private double[] layers(final SmileCalibrationResult fit, final double atmForward) {
        final double[] result = new double[nParams_ + 4];
        result[0] = fit.alpha();
        result[1] = fit.beta();
        result[2] = fit.nu();
        result[3] = fit.rho();
        if ( nParams_ >= 5 ) {
            result[4] = fit.gamma();
        }
        result[nParams_] = atmForward;
        result[nParams_ + 1] = fit.rmsError();
        result[nParams_ + 2] = fit.maxError();
        result[nParams_ + 3] = fit.endCriteriaOrdinal();
        return result;
    }

    private String gammaInfo(final String name, final SmileCalibrationResult fit) {
        return nParams_ >= 5 ? name + String.format(Locale.ROOT, "%f", fit.gamma()) : "";
    }

    private Cube sabrCalibration(final Cube marketVolCube) {
        final Cube parameters = new Cube(marketVolCube.optionDates, marketVolCube.swapTenors,
                marketVolCube.optionTimes, marketVolCube.swapLengths, nParams_ + 4, backwardFlat_);
        for ( int j = 0; j < marketVolCube.optionTimes.length; ++j ) {
            for ( int k = 0; k < marketVolCube.swapLengths.length; ++k ) {
                final Date optionDate = marketVolCube.optionDates.get(j);
                final Period swapTenor = marketVolCube.swapTenors.get(k);
                final double atmForward = atmStrike(optionDate, swapTenor);
                final SmileCalibrationResult fit = calibrate(marketVolCube, j, k, atmForward);
                if ( fit.endCriteriaOrdinal() == EndCriteria.Type.MaxIterations.ordinal() ) {
                    throw new LibraryException("global swaptions calibration failed: MaxIterations reached: \n"
                            + describe(optionDate, swapTenor, fit));
                }
                if ( !((useMaxError_ ? fit.maxError() : fit.rmsError()) < maxErrorTolerance_) ) {
                    throw new LibraryException("global swaptions calibration failed: error tolerance exceeded: \nusing "
                            + (useMaxError_ ? "maxError" : "rmsError") + " tolerance " + number(maxErrorTolerance_)
                            + ", \n" + describe(optionDate, swapTenor, fit));
                }
                final double[] layers = layers(fit, atmForward);
                for ( int i = 0; i < layers.length; ++i ) {
                    parameters.setElement(i, j, k, layers[i]);
                }
            }
        }
        parameters.updateInterpolators();
        return parameters;
    }

    private String describe(final Date optionDate, final Period swapTenor, final SmileCalibrationResult fit) {
        return "option maturity = " + optionDate + ", \nswap tenor = " + swapTenor + ", \nrms error = "
                + rate(fit.rmsError()) + ", \nmax error = " + rate(fit.maxError()) + ", \n   alpha = "
                + number(fit.alpha()) + "\n   beta = " + number(fit.beta()) + "\n   nu = " + number(fit.nu())
                + "\n   rho = " + number(fit.rho()) + gammaInfo("\n   gamma = ", fit) + "\n";
    }

    private void sabrCalibrationSection(final Cube marketVolCube, final Cube parameters, final Period swapTenor) {
        final int k = marketVolCube.swapTenors.indexOf(swapTenor);
        QL.require(k >= 0, "swap tenor not found");
        for ( int j = 0; j < marketVolCube.optionTimes.length; ++j ) {
            final Date optionDate = marketVolCube.optionDates.get(j);
            final Period tenor = marketVolCube.swapTenors.get(k);
            final double atmForward = atmStrike(optionDate, tenor);
            final SmileCalibrationResult fit = calibrate(marketVolCube, j, k, atmForward);
            final String failed = "section calibration failed: option tenor " + optionDate + ", swap tenor " + tenor;
            final String fitted = ", alpha " + number(fit.alpha()) + ", beta " + number(fit.beta()) + ", nu "
                    + number(fit.nu()) + ", rho " + number(fit.rho()) + gammaInfo(", gamma ", fit);
            final String rmsError = "error " + number(fit.rmsError());
            final String maxError = "max error " + number(fit.maxError());
            if ( fit.endCriteriaOrdinal() == EndCriteria.Type.MaxIterations.ordinal() ) {
                throw new LibraryException(failed + ": max iteration ("
                        + (endCriteria_ == null ? DEFAULT_MAX_ITERATIONS : endCriteria_.getMaxIterations()) + ")" + fitted
                        + ", " + maxError + ", " + rmsError);
            }
            if ( !((useMaxError_ ? fit.maxError() : fit.rmsError()) < maxErrorTolerance_) ) {
                throw new LibraryException(failed + ": " + (useMaxError_ ? maxError : rmsError) + fitted + ", "
                        + (useMaxError_ ? rmsError : maxError));
            }
            parameters.setPoint(optionDate, tenor, marketVolCube.optionTimes[j], marketVolCube.swapLengths[k],
                    layers(fit, atmForward));
            parameters.updateInterpolators();
        }
    }

    //
    // another beta for one swap tenor
    //

    public void recalibration(final double beta, final Period swapTenor) {
        final double[] betas = new double[nOptionTenors_];
        Arrays.fill(betas, beta);
        recalibration(betas, swapTenor);
    }

    /** @param beta one for each option tenor */
    public void recalibration(final double[] beta, final Period swapTenor) {
        if ( !(beta.length == nOptionTenors_) ) {
            throw new LibraryException("beta size (" + beta.length + ") must be equal to number of option tenors ("
                    + nOptionTenors_ + ")");
        }
        final int k = marketVolCube_ == null ? -1 : marketVolCube_.swapTenors.indexOf(swapTenor);
        if ( !(k >= 0) ) {
            throw new LibraryException("swap tenor (" + swapTenor + ") not found");
        }
        for ( int i = 0; i < nOptionTenors_; ++i ) {
            parametersGuess_.setElement(1, i, k, beta[i]);
        }
        parametersGuess_.updateInterpolators();
        sabrCalibrationSection(marketVolCube_, sparseParameters_, swapTenor);

        volCubeAtmCalibrated_ = new Cube(marketVolCube_);
        if ( isAtmCalibrated_ ) {
            fillVolatilityCube();
            sabrCalibrationSection(volCubeAtmCalibrated_, denseParameters_, swapTenor);
        }
        notifyObservers();
    }

    /**
     * @param swapLengths tenors, used as option tenors, at which the betas are given; linear between them, flat outside
     */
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
        betaInterpolation.update();
        final double[] cubeBeta = new double[optionTimes().length];
        for ( int i = 0; i < cubeBeta.length; ++i ) {
            double t = optionTimes()[i];
            if ( t < betaTimes[0] ) {
                t = betaTimes[0];
            }
            if ( t > betaTimes[beta.length - 1] ) {
                t = betaTimes[beta.length - 1];
            }
            cubeBeta[i] = betaInterpolation.op(t);
        }
        recalibration(cubeBeta, swapTenor);
    }

    //
    // smiles for the nodes of the surface at the money
    //

    private void fillVolatilityCube() {
        if ( !(atmVol_.currentLink() instanceof SwaptionVolatilityDiscrete atmVolStructure) ) {
            return; // it has no nodes
        }
        final double[] optionTimes = volCubeAtmCalibrated_.optionTimes.clone();
        final double[] swapLengths = volCubeAtmCalibrated_.swapLengths.clone();
        final double[] atmOptionTimes = merged(atmVolStructure.optionTimes(), optionTimes);
        final double[] atmSwapLengths = merged(atmVolStructure.swapLengths(), swapLengths);
        final List< Date > atmOptionDates =
                merged(atmVolStructure.optionDates(), volCubeAtmCalibrated_.optionDates, Date::lt);
        final List< Period > atmSwapTenors =
                merged(atmVolStructure.swapTenors(), volCubeAtmCalibrated_.swapTenors, Period::lt);

        createSparseSmiles();

        for ( int j = 0; j < atmOptionTimes.length; ++j ) {
            for ( int k = 0; k < atmSwapLengths.length; ++k ) {
                if ( Arrays.binarySearch(optionTimes, atmOptionTimes[j]) < 0
                        || Arrays.binarySearch(swapLengths, atmSwapLengths[k]) < 0 ) {
                    final Date optionDate = atmOptionDates.get(j);
                    final Period swapTenor = atmSwapTenors.get(k);
                    final double atmVol = atmVolatility(optionDate, swapTenor, atmStrike(optionDate, swapTenor));
                    final double[] volatilities = spreadVolInterpolation(optionDate, swapTenor);
                    for ( int i = 0; i < nStrikes_; ++i ) {
                        volatilities[i] = atmVol + volatilities[i];
                    }
                    volCubeAtmCalibrated_.setPoint(optionDate, swapTenor, atmOptionTimes[j], atmSwapLengths[k],
                            volatilities);
                }
            }
        }
        volCubeAtmCalibrated_.updateInterpolators();
    }

    private static double[] merged(final double[] a, final double[] b) {
        final TreeSet< Double > all = new TreeSet<>();
        for ( final double x : a ) {
            all.add(x);
        }
        for ( final double x : b ) {
            all.add(x);
        }
        return all.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private interface Less< T > {
        boolean lt(T a, T b);
    }

    /** Of two that are equal, such as 12 months and one year, the first list has the one that stays. */
    private static < T > List< T > merged(final List< T > a, final List< T > b, final Less< T > less) {
        final TreeSet< T > all = new TreeSet<>((x, y) -> less.lt(x, y) ? -1 : less.lt(y, x) ? 1 : 0);
        all.addAll(a);
        all.addAll(b);
        return new ArrayList<>(all);
    }

    private void createSparseSmiles() {
        sparseSmiles_ = new ArrayList<>();
        for ( final double optionTime : sparseParameters_.optionTimes ) {
            final List< SmileSection > row = new ArrayList<>();
            for ( final double swapLength : sparseParameters_.swapLengths ) {
                row.add(smileSection(optionTime, swapLength, sparseParameters_));
            }
            sparseSmiles_.add(row);
        }
    }

    /** The spreads over the volatility at the money, for the moneyness of each strike at the four nodes around. */
    private double[] spreadVolInterpolation(final Date atmOptionDate, final Period atmSwapTenor) {
        final double atmOptionTime = timeFromReference(atmOptionDate);
        final double atmTimeLength = swapLength(atmSwapTenor);
        final int row = Math.max(lowerBound(sparseParameters_.optionTimes, atmOptionTime) - 1, 0);
        final int column = Math.max(lowerBound(sparseParameters_.swapLengths, atmTimeLength) - 1, 0);
        QL.require(row + 1 < sparseSmiles_.size(), "optionTimesPreviousIndex+1 >= sparseSmiles_.size()");
        QL.require(column + 1 < sparseSmiles_.get(0).size(), "swapLengthsPreviousIndex+1 >= sparseSmiles_[0].size()");

        final double[] optionTimes = Arrays.copyOfRange(sparseParameters_.optionTimes, row, row + 2);
        final double[] swapLengths = Arrays.copyOfRange(sparseParameters_.swapLengths, column, column + 2);
        final List< Date > optionDates = sparseParameters_.optionDates.subList(row, row + 2);
        final List< Period > swapTenors = sparseParameters_.swapTenors.subList(column, column + 2);

        final double atmForward = atmStrike(atmOptionDate, atmSwapTenor);
        final double shift = atmShift(atmOptionTime, atmTimeLength);
        final double[][] forwards = new double[2][2];
        final double[][] shifts = new double[2][2];
        final double[][] volatilities = new double[2][2];
        for ( int i = 0; i < 2; ++i ) {
            for ( int j = 0; j < 2; ++j ) {
                forwards[i][j] = atmStrike(optionDates.get(i), swapTenors.get(j));
                shifts[i][j] = atmShift(optionTimes[i], swapLengths[j]);
                volatilities[i][j] = atmVolatility(optionDates.get(i), swapTenors.get(j), forwards[i][j]);
            }
        }

        final double[] result = new double[nStrikes_];
        for ( int k = 0; k < nStrikes_; ++k ) {
            final double strike = CppMath.max(atmForward + strikeSpreads_.get(k), cutoffStrike_ - shift);
            final double moneyness = (atmForward + shift) / (strike + shift);
            final Cube spreads = new Cube(optionDates, swapTenors, optionTimes, swapLengths, 1, false);
            for ( int i = 0; i < 2; ++i ) {
                for ( int j = 0; j < 2; ++j ) {
                    final double x = (forwards[i][j] + shifts[i][j]) / moneyness - shifts[i][j];
                    spreads.setElement(0, i, j,
                            sparseSmiles_.get(row + i).get(column + j).volatility(x) - volatilities[i][j]);
                }
            }
            spreads.updateInterpolators();
            result[k] = spreads.values(atmOptionTime, atmTimeLength)[0];
        }
        return result;
    }

    private static int lowerBound(final double[] sorted, final double x) {
        final int i = Arrays.binarySearch(sorted, x);
        return i >= 0 ? i : -i - 1;
    }

    //
    // smile sections
    //

    private SmileSection smileSection(final double optionTime, final double swapLength, final Cube parameters) {
        final double[] all = parameters.values(optionTime, swapLength);
        return buildSmileSection(optionTime, all[nParams_], Arrays.copyOf(all, nParams_),
                atmShift(optionTime, swapLength));
    }

    @Override
    protected SmileSection smileSectionImpl(final double optionTime, final double swapLength) {
        calculate();
        return smileSection(optionTime, swapLength, isAtmCalibrated_ ? denseParameters_ : sparseParameters_);
    }

    @Override
    protected SmileSection smileSectionImpl(final Date optionDate, final Period swapTenor) {
        return smileSectionImpl(timeFromReference(optionDate), swapLength(swapTenor));
    }

    //
    // inspectors
    //

    @Override
    protected int requiredNumberOfStrikes() {
        return 1;
    }

    @Override
    public VolatilityType volatilityType() {
        return volatilityType_;
    }

    /** One row for each swap length and in it each option time: length, time, parameters, forward, errors, end. */
    public Matrix sparseSabrParameters() {
        calculate();
        return sparseParameters_.browse();
    }

    /** As {@link #sparseSabrParameters()}, with the nodes of the surface at the money. */
    public Matrix denseSabrParameters() {
        calculate();
        QL.require(denseParameters_ != null, "not calibrated at the money");
        return denseParameters_.browse();
    }

    public Matrix marketVolCube() {
        calculate();
        return marketVolCube_.browse();
    }

    /** The volatilities for one strike spread. */
    public Matrix marketVolCube(final int i) {
        return marketVolCube_.points[i];
    }

    public Matrix volCubeAtmCalibrated() {
        calculate();
        return volCubeAtmCalibrated_.browse();
    }

    /** Matrices over the same option times and swap lengths, one for each parameter or strike. */
    private static final class Cube {

        private final Matrix[] points;
        private final Interpolation2D[] interpolators;
        private final boolean backwardFlat;
        private double[] optionTimes;
        private double[] swapLengths;
        private final List< Date > optionDates;
        private final List< Period > swapTenors;

        private Cube(final List< Date > optionDates, final List< Period > swapTenors, final double[] optionTimes,
                final double[] swapLengths, final int nLayers, final boolean backwardFlat) {
            QL.require(optionTimes.length > 1, "Cube::Cube(...): optionTimes.size()<2");
            QL.require(swapLengths.length > 1, "Cube::Cube(...): swapLengths.size()<2");
            this.optionTimes = optionTimes.clone();
            this.swapLengths = swapLengths.clone();
            this.optionDates = new ArrayList<>(optionDates);
            this.swapTenors = new ArrayList<>(swapTenors);
            this.backwardFlat = backwardFlat;
            this.points = new Matrix[nLayers];
            for ( int k = 0; k < nLayers; ++k ) {
                points[k] = new Matrix(optionTimes.length, swapLengths.length);
            }
            this.interpolators = new Interpolation2D[nLayers];
        }

        private Cube(final Cube other) {
            this(other.optionDates, other.swapTenors, other.optionTimes, other.swapLengths, other.points.length,
                    other.backwardFlat);
            for ( int k = 0; k < points.length; ++k ) {
                points[k] = new Matrix(other.points[k]);
            }
            updateInterpolators();
        }

        private void setElement(final int layer, final int row, final int column, final double x) {
            points[layer].set(row, column, x);
        }

        private void setPoint(final Date optionDate, final Period swapTenor, final double optionTime,
                final double swapLength, final double[] point) {
            final int row = lowerBound(optionTimes, optionTime);
            final int column = lowerBound(swapLengths, swapLength);
            expandLayers(row, Arrays.binarySearch(optionTimes, optionTime) < 0, column,
                    Arrays.binarySearch(swapLengths, swapLength) < 0);
            for ( int k = 0; k < points.length; ++k ) {
                points[k].set(row, column, point[k]);
            }
            optionTimes[row] = optionTime;
            swapLengths[column] = swapLength;
            optionDates.set(row, optionDate);
            swapTenors.set(column, swapTenor);
        }

        private void expandLayers(final int i, final boolean expandOptionTimes, final int j,
                final boolean expandSwapLengths) {
            if ( !expandOptionTimes && !expandSwapLengths ) {
                return;
            }
            if ( expandOptionTimes ) {
                optionTimes = withGapAt(i, optionTimes);
                optionDates.add(i, new Date());
            }
            if ( expandSwapLengths ) {
                swapLengths = withGapAt(j, swapLengths);
                swapTenors.add(j, new Period());
            }
            for ( int k = 0; k < points.length; ++k ) {
                final Matrix expanded = new Matrix(optionTimes.length, swapLengths.length);
                for ( int u = 0; u < points[k].rows(); ++u ) {
                    for ( int v = 0; v < points[k].columns(); ++v ) {
                        expanded.set(expandOptionTimes && u >= i ? u + 1 : u, expandSwapLengths && v >= j ? v + 1 : v,
                                points[k].get(u, v));
                    }
                }
                points[k] = expanded;
            }
        }

        private static double[] withGapAt(final int i, final double[] values) {
            final double[] result = new double[values.length + 1];
            System.arraycopy(values, 0, result, 0, i);
            System.arraycopy(values, i, result, i + 1, values.length - i);
            return result;
        }

        private double[] values(final double optionTime, final double swapLength) {
            final double[] result = new double[points.length];
            for ( int k = 0; k < points.length; ++k ) {
                result[k] = interpolators[k].op(optionTime, swapLength);
            }
            return result;
        }

        private void updateInterpolators() {
            final Array x = new Array(optionTimes);
            final Array y = new Array(swapLengths);
            for ( int k = 0; k < points.length; ++k ) {
                final Matrix transposed = points[k].transpose();
                // up to layer 4 in every model: with four parameters the forward too is backward flat
                final Interpolation2D interpolation = k <= 4 && backwardFlat
                        ? new BackwardflatLinearInterpolation(x, y, transposed)
                        : new BilinearInterpolation(x, y, transposed);
                interpolators[k] = new FlatExtrapolator2D(interpolation);
                interpolators[k].enableExtrapolation();
            }
        }

        private Matrix browse() {
            final Matrix result = new Matrix(swapLengths.length * optionTimes.length, points.length + 2);
            for ( int i = 0; i < swapLengths.length; ++i ) {
                for ( int j = 0; j < optionTimes.length; ++j ) {
                    final int row = i * optionTimes.length + j;
                    result.set(row, 0, swapLengths[i]);
                    result.set(row, 1, optionTimes[j]);
                    for ( int k = 0; k < points.length; ++k ) {
                        result.set(row, 2 + k, points[k].get(j, i));
                    }
                }
            }
            return result;
        }
    }
}
