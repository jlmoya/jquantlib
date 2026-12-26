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

import static org.jquantlib.util.DataFormatters.number;

import java.util.List;

import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.swaption.XabrSwaptionVolatilityCube;
import org.jquantlib.time.Period;
import org.jquantlib.util.Observer;

/**
 * ZABR volatility cube for swaptions, with the parameters alpha, beta, nu, rho and gamma; a gamma of one is close to
 * SABR.
 * <p>
 * The model has no shift: smile sections over a shifted surface at the money are refused. The type of the volatilities
 * at the money is ignored. In C++ the evaluation is an argument of the template, here it is one of the constructor.
 */
public class ZabrSwaptionVolatilityCube extends XabrSwaptionVolatilityCube {

    private static final int N_PARAMS = 5;

    private final ZabrSmileSection.Evaluation evaluation_;

    public ZabrSwaptionVolatilityCube(final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated) {
        this(atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                vegaWeightedSmileFit, parametersGuess, isParameterFixed, isAtmCalibrated,
                ZabrSmileSection.Evaluation.ShortMaturityLognormal);
    }

    public ZabrSwaptionVolatilityCube(final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated, final ZabrSmileSection.Evaluation evaluation) {
        this(atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                vegaWeightedSmileFit, parametersGuess, isParameterFixed, isAtmCalibrated, evaluation, null,
                Constants.NULL_REAL, null, Constants.NULL_REAL, false, 50, false, 0.0001);
    }

    public ZabrSwaptionVolatilityCube(final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated, final ZabrSmileSection.Evaluation evaluation,
            final EndCriteria endCriteria, final double maxErrorTolerance, final OptimizationMethod optMethod,
            final double errorAccept, final boolean useMaxError, final int maxGuesses, final boolean backwardFlat,
            final double cutoffStrike) {
        this(atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                vegaWeightedSmileFit, parametersGuess, isParameterFixed, isAtmCalibrated, evaluation, endCriteria,
                maxErrorTolerance, optMethod, errorAccept, useMaxError, maxGuesses, backwardFlat, cutoffStrike, false);
    }

    public ZabrSwaptionVolatilityCube(final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated, final ZabrSmileSection.Evaluation evaluation,
            final EndCriteria endCriteria, final double maxErrorTolerance, final OptimizationMethod optMethod,
            final double errorAccept, final boolean useMaxError, final int maxGuesses, final boolean backwardFlat,
            final double cutoffStrike, final boolean singlePassCalibration) {
        super(N_PARAMS, atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase,
                shortSwapIndexBase, vegaWeightedSmileFit, parametersGuess, isParameterFixed, isAtmCalibrated, endCriteria,
                maxErrorTolerance, optMethod, errorAccept, useMaxError, maxGuesses, backwardFlat, cutoffStrike,
                singlePassCalibration);
        this.evaluation_ = evaluation;
    }

    @Override
    protected SmileCalibrationResult calibrateCell(final Array strikes, final Array vols, final double t,
            final double forward, final double[] guess, final double shift) {
        final boolean[] isFixed = isParameterFixed();
        if ( !(isFixed.length >= N_PARAMS) ) {
            throw new LibraryException(
                    "ZABR model requires " + N_PARAMS + " fixed flags, but " + isFixed.length + " provided");
        }
        final ZabrInterpolation zabr = new ZabrInterpolation(strikes, vols, t, forward, guess[0], guess[1], guess[2],
                guess[3], guess[4], isFixed[0], isFixed[1], isFixed[2], isFixed[3], isFixed[4], vegaWeightedSmileFit_,
                endCriteria(), optMethod(), errorAccept(), useMaxError(), maxGuesses(), evaluation_);
        zabr.update();
        return new SmileCalibrationResult(zabr.alpha(), zabr.beta(), zabr.nu(), zabr.rho(), zabr.gamma(),
                zabr.rmsError(), zabr.maxError(), zabr.endCriteria().ordinal(), zabr.interpolationWeights());
    }

    @Override
    protected SmileSection buildSmileSection(final double optionTime, final double forward, final double[] params,
            final double shift) {
        if ( !Closeness.isClose(shift, 0.0) ) {
            throw new LibraryException(
                    "ZABR model does not support shifted volatilities; shift = " + number(shift) + " was provided");
        }
        return new ZabrSmileSection(optionTime, forward, params, evaluation_);
    }
}
