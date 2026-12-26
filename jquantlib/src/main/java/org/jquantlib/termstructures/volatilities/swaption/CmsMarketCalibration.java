/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
 */
/*
 Copyright (C) 2007 Marco Bianchetti
 Copyright (C) 2006, 2007 Giorgio Facchinetti
 Copyright (C) 2014 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/
*/
package org.jquantlib.termstructures.volatilities.swaption;

import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;
import org.jquantlib.math.optimization.CostFunction;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.math.optimization.Problem;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.time.Period;

/**
 * Fits the betas of a {@link SabrSwaptionVolatilityCube} and the mean reversion of the pricers to a {@link CmsMarket}:
 * C++ {@code ql/termstructures/volatility/swaption/cmsmarketcalibration.hpp} of QuantLib v1.44.1.
 * <p>
 * There is one beta for each swap tenor, or one for each swap tenor and length, or for each swap tenor a curve
 * {@code betaInf + (beta0 - betaInf) exp(-decay t)}. The mean reversion follows behind the betas if it is free.
 */
public class CmsMarketCalibration {

    public enum CalibrationType {OnSpread, OnPrice, OnForwardCmsPrice}

    /** betaInf, beta0 and the decay of a curve of betas */
    private static final int PARAMETRIC_PARAMETERS = 3;
    private static final int DECAY = 2;

    public final Handle< SwaptionVolatilityStructure > volCube_;
    public final CmsMarket cmsMarket_;
    public final Matrix weights_;
    public final CalibrationType calibrationType_;

    public Matrix sparseSabrParameters_;
    public Matrix denseSabrParameters_;
    public Matrix browseCmsMarket_;

    private double error_;
    private EndCriteria.Type endCriteria_;

    //
    // public constructor
    //

    public CmsMarketCalibration(final Handle< SwaptionVolatilityStructure > volCube, final CmsMarket cmsMarket,
            final Matrix weights, final CalibrationType calibrationType) {
        this.volCube_ = volCube;
        this.cmsMarket_ = cmsMarket;
        this.weights_ = weights;
        this.calibrationType_ = calibrationType;

        QL.require(weights.rows() == cmsMarket_.swapLengths().size(),
                "weights number of rows (" + weights.rows() + ") must be equal to number of swap lengths ("
                        + cmsMarket_.swapLengths().size() + ")");
        if ( !(weights.columns() == cmsMarket_.swapTenors().size()) ) {
            // C++ does not close the last parenthesis
            throw new LibraryException("weights number of columns (" + weights.columns()
                    + ") must be equal to number of swap indexes (" + cmsMarket_.swapTenors().size());
        }
    }

    public double error() {
        return error_;
    }

    public EndCriteria.Type endCriteria() {
        return endCriteria_;
    }

    //
    // static transform functions (deterministic — cross-validated TIGHT)
    //

    /** The square root of the decay, or a beta transformed. */
    private static double parameterTransformInverse(final int parameter, final double value) {
        return parameter == DECAY ? Math.sqrt(value) : betaTransformInverse(value);
    }

    private static double parameterTransformDirect(final int parameter, final double y) {
        return parameter == DECAY ? y * y : betaTransformDirect(y);
    }

    public static double betaTransformInverse(final double beta) {
        return Math.sqrt(-JQuantMath.log(beta));
    }

    public static double betaTransformDirect(final double y) {
        return Math.max(Math.min(Math.abs(y) < 10.0 ? JQuantMath.exp(-(y * y)) : 0.0, 0.999999), 0.000001);
    }

    public static double reversionTransformInverse(final double reversion) {
        return reversion * reversion;
    }

    public static double reversionTransformDirect(final double y) {
        return Math.sqrt(y);
    }

    //
    // compute (constant beta)
    //

    public Array compute(final EndCriteria endCriteria, final OptimizationMethod method, final Array guess,
            final boolean isMeanReversionFixed) {
        final int nSwapTenors = cmsMarket_.swapTenors().size();
        QL.require(isMeanReversionFixed || guess.size() == nSwapTenors + 1,
                "if mean reversion is not fixed, a guess must be provided");
        QL.require(nSwapTenors == guess.size() || nSwapTenors == guess.size() - 1,
                "guess size (" + guess.size() + ") must be equal to swap tenors size (" + nSwapTenors
                        + ") or greater by one if mean reversion is given as last element");
        final boolean isMeanReversionGiven = (nSwapTenors == guess.size() - 1);
        final int nBeta = guess.size() - (isMeanReversionGiven ? 1 : 0);
        Array result;
        if ( isMeanReversionFixed ) {
            final NoConstraint constraint = new NoConstraint();
            final double fixedMeanReversion = isMeanReversionGiven ? guess.get(nBeta) : Constants.NULL_REAL;
            final Array betasGuess = new Array(nBeta);
            for ( int i = 0; i < nBeta; ++i ) {
                betasGuess.set(i, guess.get(i));
            }
            final ObjectiveFunction2 costFunction = new ObjectiveFunction2(this,
                    fixedMeanReversion == Constants.NULL_REAL ? Constants.NULL_REAL
                            : reversionTransformInverse(fixedMeanReversion));
            final Problem problem = new Problem(costFunction, constraint, betasGuess);
            endCriteria_ = method.minimize(problem, endCriteria);
            final Array tmp = problem.currentValue();
            error_ = costFunction.value(tmp);
            result = new Array(nBeta + (isMeanReversionGiven ? 1 : 0));
            for ( int i = 0; i < nBeta; ++i ) {
                result.set(i, betaTransformDirect(tmp.get(i)));
            }
            if ( isMeanReversionGiven ) {
                result.set(nBeta, fixedMeanReversion);
            }
        } else {
            final NoConstraint constraint = new NoConstraint();
            final ObjectiveFunction costFunction = new ObjectiveFunction(this);
            final Array betaReversionGuess = new Array(nBeta + 1);
            for ( int i = 0; i < nBeta; ++i ) {
                betaReversionGuess.set(i, betaTransformInverse(guess.get(i)));
            }
            betaReversionGuess.set(nBeta, reversionTransformInverse(guess.get(nBeta)));
            final Problem problem = new Problem(costFunction, constraint, betaReversionGuess);
            endCriteria_ = method.minimize(problem, endCriteria);
            result = problem.currentValue().clone();
            error_ = costFunction.value(result);
            for ( int i = 0; i < nBeta; ++i ) {
                result.set(i, betaTransformDirect(result.get(i)));
            }
            result.set(nBeta, reversionTransformDirect(result.get(nBeta)));
        }
        final SabrSwaptionVolatilityCube volCubeBySabr = (SabrSwaptionVolatilityCube) volCube_.currentLink();
        volCubeBySabr.updateAfterRecalibration();
        sparseSabrParameters_ = volCubeBySabr.sparseSabrParameters();
        denseSabrParameters_ = volCubeBySabr.denseSabrParameters();
        browseCmsMarket_ = cmsMarket_.browse();

        return result;
    }

    //
    // compute (beta termstructure)
    //

    public Matrix compute(final EndCriteria endCriteria, final OptimizationMethod method, final Matrix guess,
            final boolean isMeanReversionFixed) {
        return compute(endCriteria, method, guess, isMeanReversionFixed, Constants.NULL_REAL);
    }

    public Matrix compute(final EndCriteria endCriteria, final OptimizationMethod method, final Matrix guess,
            final boolean isMeanReversionFixed, final double meanReversionGuess) {
        final int nSwapTenors = cmsMarket_.swapTenors().size();
        final int nSwapLengths = cmsMarket_.swapLengths().size();
        QL.require(isMeanReversionFixed || meanReversionGuess != Constants.NULL_REAL,
                "if mean reversion is not fixed, a guess must be provided");
        QL.require(nSwapTenors == guess.columns(),
                "number of swap tenors (" + nSwapTenors + ") must be equal to number of guess columns ("
                        + guess.columns() + ")");
        QL.require(nSwapLengths == guess.rows(),
                "number of swap lengths (" + nSwapLengths + ") must be equal to number of guess rows (" + guess.rows()
                        + ")");
        Matrix result;
        final int nBeta = nSwapTenors * nSwapLengths;
        if ( isMeanReversionFixed ) {
            final NoConstraint constraint = new NoConstraint();
            final Array betasGuess = new Array(nBeta);
            for ( int i = 0; i < nSwapTenors; ++i ) {
                for ( int j = 0; j < nSwapLengths; ++j ) {
                    betasGuess.set(i * nSwapLengths + j, betaTransformInverse(guess.get(j, i)));
                }
            }
            final ObjectiveFunction4 costFunction = new ObjectiveFunction4(this,
                    meanReversionGuess == Constants.NULL_REAL ? meanReversionGuess
                            : reversionTransformInverse(meanReversionGuess));
            final Problem problem = new Problem(costFunction, constraint, betasGuess);
            endCriteria_ = method.minimize(problem, endCriteria);
            final Array tmp = problem.currentValue();
            error_ = costFunction.value(tmp);
            result = new Matrix(nSwapLengths, nSwapTenors + (meanReversionGuess != Constants.NULL_REAL ? 1 : 0));
            for ( int i = 0; i < nSwapTenors; ++i ) {
                for ( int j = 0; j < nSwapLengths; ++j ) {
                    result.set(j, i, betaTransformDirect(tmp.get(i * nSwapLengths + j)));
                }
            }
            if ( meanReversionGuess != Constants.NULL_REAL ) {
                for ( int j = 0; j < nSwapLengths; ++j ) {
                    result.set(j, nSwapTenors, meanReversionGuess);
                }
            }
        } else {
            final NoConstraint constraint = new NoConstraint();
            final Array betasReversionGuess = new Array(nBeta + 1);
            for ( int i = 0; i < nSwapTenors; ++i ) {
                for ( int j = 0; j < nSwapLengths; ++j ) {
                    betasReversionGuess.set(i * nSwapLengths + j, betaTransformInverse(guess.get(j, i)));
                }
            }
            betasReversionGuess.set(nBeta, reversionTransformInverse(meanReversionGuess));
            final ObjectiveFunction3 costFunction = new ObjectiveFunction3(this);
            final Problem problem = new Problem(costFunction, constraint, betasReversionGuess);
            endCriteria_ = method.minimize(problem, endCriteria);
            final Array tmp = problem.currentValue();
            error_ = costFunction.value(tmp);
            result = new Matrix(nSwapLengths, nSwapTenors + 1);
            for ( int i = 0; i < nSwapTenors; ++i ) {
                for ( int j = 0; j < nSwapLengths; ++j ) {
                    result.set(j, i, betaTransformDirect(tmp.get(i * nSwapLengths + j)));
                }
            }
            for ( int j = 0; j < nSwapLengths; ++j ) {
                result.set(j, nSwapTenors, reversionTransformDirect(tmp.get(nBeta)));
            }
        }
        final SabrSwaptionVolatilityCube volCubeBySabr = (SabrSwaptionVolatilityCube) volCube_.currentLink();
        volCubeBySabr.updateAfterRecalibration();
        sparseSabrParameters_ = volCubeBySabr.sparseSabrParameters();
        denseSabrParameters_ = volCubeBySabr.denseSabrParameters();
        browseCmsMarket_ = cmsMarket_.browse();

        return result;
    }

    //
    // computeParametric (beta parametric termstructure)
    //

    public Matrix computeParametric(final EndCriteria endCriteria, final OptimizationMethod method, final Matrix guess,
            final boolean isMeanReversionFixed) {
        return computeParametric(endCriteria, method, guess, isMeanReversionFixed, Constants.NULL_REAL);
    }

    public Matrix computeParametric(final EndCriteria endCriteria, final OptimizationMethod method, final Matrix guess,
            final boolean isMeanReversionFixed, final double meanReversionGuess) {
        final int nSwapTenors = cmsMarket_.swapTenors().size();
        QL.require(isMeanReversionFixed || meanReversionGuess != Constants.NULL_REAL,
                "if mean reversion is not fixed, a guess must be provided");
        QL.require(nSwapTenors == guess.columns(),
                "number of swap tenors (" + nSwapTenors + ") must be equal to number of guess columns ("
                        + guess.columns() + ")");
        QL.require(PARAMETRIC_PARAMETERS == guess.rows(),
                "number of parameters (" + PARAMETRIC_PARAMETERS + ") must be equal to number of guess rows (" + guess.rows() + ")");

        Matrix result;
        final int nParams = nSwapTenors * PARAMETRIC_PARAMETERS;
        if ( isMeanReversionFixed ) {
            final NoConstraint constraint = new NoConstraint();
            final Array betasGuess = new Array(nParams);
            for ( int i = 0; i < nSwapTenors; ++i ) {
                for ( int j = 0; j < PARAMETRIC_PARAMETERS; ++j ) {
                    betasGuess.set(i * PARAMETRIC_PARAMETERS + j, parameterTransformInverse(j, guess.get(j, i)));
                }
            }
            final ObjectiveFunction5 costFunction = new ObjectiveFunction5(this,
                    meanReversionGuess == Constants.NULL_REAL ? meanReversionGuess
                            : reversionTransformInverse(meanReversionGuess));
            final Problem problem = new Problem(costFunction, constraint, betasGuess);
            endCriteria_ = method.minimize(problem, endCriteria);
            final Array tmp = problem.currentValue();
            error_ = costFunction.value(tmp);
            result = new Matrix(PARAMETRIC_PARAMETERS,
                    nSwapTenors + (meanReversionGuess != Constants.NULL_REAL ? 1 : 0));
            for ( int i = 0; i < nSwapTenors; ++i ) {
                for ( int j = 0; j < PARAMETRIC_PARAMETERS; ++j ) {
                    result.set(j, i, parameterTransformDirect(j, tmp.get(i * PARAMETRIC_PARAMETERS + j)));
                }
            }
            if ( meanReversionGuess != Constants.NULL_REAL ) {
                for ( int j = 0; j < PARAMETRIC_PARAMETERS; ++j ) {
                    result.set(j, nSwapTenors, meanReversionGuess);
                }
            }
        } else {
            final NoConstraint constraint = new NoConstraint();
            final Array betasReversionGuess = new Array(nParams + 1);
            for ( int i = 0; i < nSwapTenors; ++i ) {
                for ( int j = 0; j < PARAMETRIC_PARAMETERS; ++j ) {
                    betasReversionGuess.set(i * PARAMETRIC_PARAMETERS + j,
                            parameterTransformInverse(j, guess.get(j, i)));
                }
            }
            betasReversionGuess.set(nParams, reversionTransformInverse(meanReversionGuess));
            final ObjectiveFunction6 costFunction = new ObjectiveFunction6(this);
            final Problem problem = new Problem(costFunction, constraint, betasReversionGuess);
            endCriteria_ = method.minimize(problem, endCriteria);
            final Array tmp = problem.currentValue();
            error_ = costFunction.value(tmp);
            result = new Matrix(PARAMETRIC_PARAMETERS, nSwapTenors + 1);
            for ( int i = 0; i < nSwapTenors; ++i ) {
                for ( int j = 0; j < PARAMETRIC_PARAMETERS; ++j ) {
                    result.set(j, i, parameterTransformDirect(j, tmp.get(i * PARAMETRIC_PARAMETERS + j)));
                }
            }
            for ( int j = 0; j < PARAMETRIC_PARAMETERS; ++j ) {
                result.set(j, nSwapTenors, reversionTransformDirect(tmp.get(nParams)));
            }
        }

        final SabrSwaptionVolatilityCube volCubeBySabr = (SabrSwaptionVolatilityCube) volCube_.currentLink();
        volCubeBySabr.updateAfterRecalibration();
        sparseSabrParameters_ = volCubeBySabr.sparseSabrParameters();
        denseSabrParameters_ = volCubeBySabr.denseSabrParameters();
        browseCmsMarket_ = cmsMarket_.browse();

        return result;
    }

    //
    // Objective functions (inner classes mirroring the C++ anonymous-namespace cost functions)
    //

    private static class ObjectiveFunction extends CostFunction {
        protected final CmsMarketCalibration smileAndCms_;
        protected final Handle< SwaptionVolatilityStructure > volCube_;
        protected final CmsMarket cmsMarket_;
        protected final Matrix weights_;
        protected final CalibrationType calibrationType_;

        ObjectiveFunction(final CmsMarketCalibration smileAndCms) {
            this.smileAndCms_ = smileAndCms;
            this.volCube_ = smileAndCms.volCube_;
            this.cmsMarket_ = smileAndCms.cmsMarket_;
            this.weights_ = smileAndCms.weights_;
            this.calibrationType_ = smileAndCms.calibrationType_;
        }

        @Override
        public double value(final Array x) {
            updateVolatilityCubeAndCmsMarket(x);
            return switchErrorFunctionOnCalibrationType();
        }

        /** One curve of betas for each swap tenor, from the start of {@code x}. */
        protected final void recalibrateToCurves(final Array x) {
            final SwaptionVolatilityStructure volCube = smileAndCms_.volCube_.currentLink();
            final List< Period > swapTenors = cmsMarket_.swapTenors();
            final List< Period > swapLengths = cmsMarket_.swapLengths();
            for ( int i = 0; i < swapTenors.size(); ++i ) {
                final double betaInf = betaTransformDirect(x.get(PARAMETRIC_PARAMETERS * i));
                final double beta0 = betaTransformDirect(x.get(1 + PARAMETRIC_PARAMETERS * i));
                final double decay = parameterTransformDirect(DECAY, x.get(DECAY + PARAMETRIC_PARAMETERS * i));
                final double[] beta = new double[swapLengths.size()];
                for ( int j = 0; j < beta.length; ++j ) {
                    final double t = volCube.timeFromReference(volCube.optionDateFromTenor(swapLengths.get(j)));
                    beta[j] = betaInf + (beta0 - betaInf) * JQuantMath.exp(-decay * t);
                }
                ((SabrSwaptionVolatilityCube) volCube_.currentLink()).recalibration(swapLengths, beta,
                        swapTenors.get(i));
            }
        }

        @Override
        public Array values(final Array x) {
            updateVolatilityCubeAndCmsMarket(x);
            return switchErrorsFunctionOnCalibrationType();
        }

        protected void updateVolatilityCubeAndCmsMarket(final Array x) {
            final List< Period > swapTenors = cmsMarket_.swapTenors();
            final int nSwapTenors = swapTenors.size();
            QL.require(nSwapTenors + 1 == x.size(), "bad calibration guess nSwapTenors+1 != x.size()");
            final SabrSwaptionVolatilityCube volCubeBySabr = (SabrSwaptionVolatilityCube) volCube_.currentLink();
            for ( int i = 0; i < nSwapTenors; ++i ) {
                volCubeBySabr.recalibration(betaTransformDirect(x.get(i)), swapTenors.get(i));
            }
            final double meanReversion = reversionTransformDirect(x.get(nSwapTenors));
            cmsMarket_.reprice(volCube_, meanReversion);
        }

        protected double switchErrorFunctionOnCalibrationType() {
            switch ( calibrationType_ ) {
                case OnSpread:
                    return cmsMarket_.weightedSpreadError(weights_);
                case OnPrice:
                    return cmsMarket_.weightedSpotNpvError(weights_);
                case OnForwardCmsPrice:
                    return cmsMarket_.weightedFwdNpvError(weights_);
                case null:
                    throw new LibraryException("unknown/illegal calibration type");
            }
        }

        protected Array switchErrorsFunctionOnCalibrationType() {
            switch ( calibrationType_ ) {
                case OnSpread:
                    return cmsMarket_.weightedSpreadErrors(weights_);
                case OnPrice:
                    return cmsMarket_.weightedSpotNpvErrors(weights_);
                case OnForwardCmsPrice:
                    return cmsMarket_.weightedFwdNpvErrors(weights_);
                case null:
                    throw new LibraryException("unknown/illegal calibration type");
            }
        }
    }

    /** Constant beta, fixed mean reversion. */
    private static final class ObjectiveFunction2 extends ObjectiveFunction {
        private final double fixedMeanReversion_;

        ObjectiveFunction2(final CmsMarketCalibration smileAndCms, final double fixedMeanReversion) {
            super(smileAndCms);
            this.fixedMeanReversion_ = fixedMeanReversion;
        }

        @Override
        protected void updateVolatilityCubeAndCmsMarket(final Array x) {
            final List< Period > swapTenors = cmsMarket_.swapTenors();
            final int nSwapTenors = swapTenors.size();
            QL.require(nSwapTenors == x.size(), "bad calibration guess nSwapTenors != x.size()");
            final SabrSwaptionVolatilityCube volCubeBySabr = (SabrSwaptionVolatilityCube) volCube_.currentLink();
            for ( int i = 0; i < nSwapTenors; ++i ) {
                volCubeBySabr.recalibration(betaTransformDirect(x.get(i)), swapTenors.get(i));
            }
            cmsMarket_.reprice(volCube_, fixedMeanReversion_ == Constants.NULL_REAL ? Constants.NULL_REAL
                    : reversionTransformDirect(fixedMeanReversion_));
        }
    }

    /** Beta termstructure, free mean reversion. */
    private static final class ObjectiveFunction3 extends ObjectiveFunction {
        ObjectiveFunction3(final CmsMarketCalibration smileAndCms) {
            super(smileAndCms);
        }

        @Override
        protected void updateVolatilityCubeAndCmsMarket(final Array x) {
            final List< Period > swapTenors = cmsMarket_.swapTenors();
            final List< Period > swapLengths = cmsMarket_.swapLengths();
            final int nSwapTenors = swapTenors.size();
            final int nSwapLengths = swapLengths.size();
            QL.require((nSwapLengths * nSwapTenors) + 1 == x.size(),
                    "bad calibration guess (nSwapLengths*nSwapTenors)+1 != x.size()");
            final SabrSwaptionVolatilityCube volCubeBySabr = (SabrSwaptionVolatilityCube) volCube_.currentLink();
            for ( int i = 0; i < nSwapTenors; ++i ) {
                final double[] beta = new double[nSwapLengths];
                for ( int j = 0; j < nSwapLengths; ++j ) {
                    beta[j] = betaTransformDirect(x.get(i * nSwapLengths + j));
                }
                volCubeBySabr.recalibration(swapLengths, beta, swapTenors.get(i));
            }
            final double meanReversion = reversionTransformDirect(x.get(nSwapLengths * nSwapTenors));
            cmsMarket_.reprice(volCube_, meanReversion);
        }
    }

    /** Beta termstructure, fixed mean reversion. */
    private static final class ObjectiveFunction4 extends ObjectiveFunction {
        private final double fixedMeanReversion_;

        ObjectiveFunction4(final CmsMarketCalibration smileAndCms, final double fixedMeanReversion) {
            super(smileAndCms);
            this.fixedMeanReversion_ = fixedMeanReversion;
        }

        @Override
        protected void updateVolatilityCubeAndCmsMarket(final Array x) {
            final List< Period > swapTenors = cmsMarket_.swapTenors();
            final List< Period > swapLengths = cmsMarket_.swapLengths();
            final int nSwapTenors = swapTenors.size();
            final int nSwapLengths = swapLengths.size();
            QL.require((nSwapLengths * nSwapTenors) == x.size(),
                    "bad calibration guess (nSwapLengths*nSwapTenors) != x.size()");
            final SabrSwaptionVolatilityCube volCubeBySabr = (SabrSwaptionVolatilityCube) volCube_.currentLink();
            for ( int i = 0; i < nSwapTenors; ++i ) {
                final double[] beta = new double[nSwapLengths];
                for ( int j = 0; j < nSwapLengths; ++j ) {
                    beta[j] = betaTransformDirect(x.get(i * nSwapLengths + j));
                }
                volCubeBySabr.recalibration(swapLengths, beta, swapTenors.get(i));
            }
            cmsMarket_.reprice(volCube_, fixedMeanReversion_ == Constants.NULL_REAL ? Constants.NULL_REAL
                    : reversionTransformDirect(fixedMeanReversion_));
        }
    }

    /** Beta parametric termstructure, fixed mean reversion. */
    private static final class ObjectiveFunction5 extends ObjectiveFunction {
        private final double fixedMeanReversion_;

        ObjectiveFunction5(final CmsMarketCalibration smileAndCms, final double fixedMeanReversion) {
            super(smileAndCms);
            this.fixedMeanReversion_ = fixedMeanReversion;
        }

        @Override
        protected void updateVolatilityCubeAndCmsMarket(final Array x) {
            final int nSwapTenors = cmsMarket_.swapTenors().size();
            QL.require(PARAMETRIC_PARAMETERS * nSwapTenors == x.size(),
                    "bad calibration guess (nParametricParameters*nSwapTenors) != x.size()");
            recalibrateToCurves(x);
            cmsMarket_.reprice(volCube_, fixedMeanReversion_ == Constants.NULL_REAL ? Constants.NULL_REAL
                    : reversionTransformDirect(fixedMeanReversion_));
        }
    }

    /** Beta parametric termstructure, free mean reversion. */
    private static final class ObjectiveFunction6 extends ObjectiveFunction {
        ObjectiveFunction6(final CmsMarketCalibration smileAndCms) {
            super(smileAndCms);
        }

        @Override
        protected void updateVolatilityCubeAndCmsMarket(final Array x) {
            final int nSwapTenors = cmsMarket_.swapTenors().size();
            QL.require(PARAMETRIC_PARAMETERS * nSwapTenors + 1 == x.size(),
                    "bad calibration guess (nParametricParameters*nSwapTenors)+1 != x.size()");
            recalibrateToCurves(x);
            final double meanReversion = reversionTransformDirect(x.get(PARAMETRIC_PARAMETERS * nSwapTenors));
            cmsMarket_.reprice(volCube_, meanReversion);
        }
    }
}
