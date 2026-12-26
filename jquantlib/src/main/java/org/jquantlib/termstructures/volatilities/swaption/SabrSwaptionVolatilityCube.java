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

import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.math.Constants;
import org.jquantlib.math.interpolations.SABRInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.EndCriteria;
import org.jquantlib.math.optimization.OptimizationMethod;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.volatilities.SabrSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.time.Period;

/** SABR volatility cube for swaptions, with the parameters alpha, beta, nu and rho. */
public class SabrSwaptionVolatilityCube extends XabrSwaptionVolatilityCube {

    protected static final int N_PARAMS = 4;

    public SabrSwaptionVolatilityCube(final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated) {
        this(atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                vegaWeightedSmileFit, parametersGuess, isParameterFixed, isAtmCalibrated, null, Constants.NULL_REAL,
                null, Constants.NULL_REAL, false, 50, false, 0.0001);
    }

    public SabrSwaptionVolatilityCube(final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated, final EndCriteria endCriteria, final double maxErrorTolerance,
            final OptimizationMethod optMethod, final double errorAccept, final boolean useMaxError,
            final int maxGuesses, final boolean backwardFlat, final double cutoffStrike) {
        this(atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase, shortSwapIndexBase,
                vegaWeightedSmileFit, parametersGuess, isParameterFixed, isAtmCalibrated, endCriteria,
                maxErrorTolerance, optMethod, errorAccept, useMaxError, maxGuesses, backwardFlat, cutoffStrike, false);
    }

    public SabrSwaptionVolatilityCube(final Handle< SwaptionVolatilityStructure > atmVolStructure,
            final List< Period > optionTenors, final List< Period > swapTenors, final List< Double > strikeSpreads,
            final List< List< Handle< Quote > > > volSpreads, final SwapIndex swapIndexBase,
            final SwapIndex shortSwapIndexBase, final boolean vegaWeightedSmileFit,
            final List< List< Handle< Quote > > > parametersGuess, final boolean[] isParameterFixed,
            final boolean isAtmCalibrated, final EndCriteria endCriteria, final double maxErrorTolerance,
            final OptimizationMethod optMethod, final double errorAccept, final boolean useMaxError,
            final int maxGuesses, final boolean backwardFlat, final double cutoffStrike,
            final boolean singlePassCalibration) {
        super(N_PARAMS, atmVolStructure, optionTenors, swapTenors, strikeSpreads, volSpreads, swapIndexBase,
                shortSwapIndexBase, vegaWeightedSmileFit, parametersGuess, isParameterFixed, isAtmCalibrated, endCriteria,
                maxErrorTolerance, optMethod, errorAccept, useMaxError, maxGuesses, backwardFlat, cutoffStrike,
                singlePassCalibration);
        QL.require(isParameterFixed.length >= N_PARAMS, "not enough flags for the parameters");
    }

    @Override
    protected SmileCalibrationResult calibrateCell(final Array strikes, final Array vols, final double t,
            final double forward, final double[] guess, final double shift) {
        final boolean[] isFixed = isParameterFixed();
        final SABRInterpolation sabr = new SABRInterpolation(strikes, vols, t, forward, guess[0], guess[1], guess[2],
                guess[3], isFixed[0], isFixed[1], isFixed[2], isFixed[3], vegaWeightedSmileFit_, endCriteria(),
                optMethod(), errorAccept(), useMaxError(), maxGuesses(), shift, volatilityType());
        sabr.update();
        return new SmileCalibrationResult(sabr.alpha(), sabr.beta(), sabr.nu(), sabr.rho(), sabr.rmsError(),
                sabr.maxError(), sabr.endCriteria().ordinal(), sabr.interpolationWeights());
    }

    @Override
    protected SmileSection buildSmileSection(final double optionTime, final double forward, final double[] params,
            final double shift) {
        return new SabrSmileSection(optionTime, forward, params, shift, volatilityType());
    }
}
