/*
 Copyright (C) 2026 JQuantLib migration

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
 Copyright (C) 2013 Yue Tian
*/

package org.jquantlib.experimental.barrieroption;

import org.jquantlib.QL;
import org.jquantlib.instruments.Option;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.distributions.NormalDistribution;
import org.jquantlib.math.interpolations.AbstractInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.pricingengines.BlackFormula;

/**
 * Vanna/Volga interpolation between three discrete (strike, vol) points, the second of them at the money, used by the
 * Vanna/Volga barrier engines to imply the volatility of a vanilla option at any strike.
 *
 * <p>C++ parity: v1.44.1 ql/experimental/barrieroption/vannavolgainterpolation.hpp.
 *
 * @author JQuantLib migration
 */
public class VannaVolgaInterpolation extends AbstractInterpolation {

    /** The strikes must be sorted. */
    public VannaVolgaInterpolation(final Array strikes, final Array vols, final double spot, final double dDiscount,
            final double fDiscount, final double T) {
        super.impl = new VannaVolgaInterpolationImpl(strikes, vols, spot, dDiscount, fDiscount, T);
        super.impl.update();
    }

    private class VannaVolgaInterpolationImpl extends AbstractInterpolation.Impl {

        private final double spot;
        private final double dDiscount;
        private final double fDiscount;
        private final double T;

        private double atmVol;
        private double fwd;
        private double[] premiaBS;
        private double[] premiaMKT;
        private double[] vegas;

        VannaVolgaInterpolationImpl(final Array strikes, final Array vols, final double spot, final double dDiscount,
                final double fDiscount, final double T) {
            super(strikes, vols, 3);
            QL.require(strikes.size() == 3,
                    "Vanna Volga Interpolator only interpolates 3 volatilities in strike space");
            this.spot = spot;
            this.dDiscount = dDiscount;
            this.fDiscount = fDiscount;
            this.T = T;
        }

        /**
         * C++ appends the premia of every update to those of the first one, which stay in use (v1.44.1
         * vannavolgainterpolation.hpp:99-108): only the volatility at the money follows the data.
         */
        @Override
        public void update() {
            // the second volatility is the one at the money
            atmVol = vy.get(1);
            fwd = spot * fDiscount / dDiscount;
            if ( premiaBS != null ) {
                return;
            }
            premiaBS = new double[3];
            premiaMKT = new double[3];
            vegas = new double[3];
            for ( int i = 0; i < 3; i++ ) {
                premiaBS[i] = BlackFormula.blackFormula(Option.Type.Call, vx.get(i), fwd, atmVol * Math.sqrt(T),
                        dDiscount);
                premiaMKT[i] = BlackFormula.blackFormula(Option.Type.Call, vx.get(i), fwd, vy.get(i) * Math.sqrt(T),
                        dDiscount);
                vegas[i] = vega(vx.get(i));
            }
        }

        @Override
        public double op(final double k) {
            final double k0 = vx.get(0);
            final double k1 = vx.get(1);
            final double k2 = vx.get(2);
            final double vegaK = vega(k);
            final double x1 = vegaK / vegas[0] * (JQuantMath.log(k1 / k) * JQuantMath.log(k2 / k)) / (
                    JQuantMath.log(k1 / k0) * JQuantMath.log(k2 / k0));
            final double x2 = vegaK / vegas[1] * (JQuantMath.log(k / k0) * JQuantMath.log(k2 / k)) / (
                    JQuantMath.log(k1 / k0) * JQuantMath.log(k2 / k1));
            final double x3 = vegaK / vegas[2] * (JQuantMath.log(k / k0) * JQuantMath.log(k / k1)) / (
                    JQuantMath.log(k2 / k0) * JQuantMath.log(k2 / k1));

            final double cBS = BlackFormula.blackFormula(Option.Type.Call, k, fwd, atmVol * Math.sqrt(T), dDiscount);
            final double c =
                    cBS + x1 * (premiaMKT[0] - premiaBS[0]) + x2 * (premiaMKT[1] - premiaBS[1]) + x3 * (premiaMKT[2]
                            - premiaBS[2]);
            final double std = BlackFormula.blackFormulaImpliedStdDev(Option.Type.Call, k, fwd, c, dDiscount);
            return std / Math.sqrt(T);
        }

        @Override
        public double primitive(final double x) {
            throw new LibraryException("Vanna Volga primitive not implemented");
        }

        @Override
        public double derivative(final double x) {
            throw new LibraryException("Vanna Volga derivative not implemented");
        }

        @Override
        public double secondDerivative(final double x) {
            throw new LibraryException("Vanna Volga secondDerivative not implemented");
        }

        private double vega(final double k) {
            final double d1 = (JQuantMath.log(fwd / k) + 0.5 * atmVol * atmVol * T) / (atmVol * Math.sqrt(T));
            final NormalDistribution norm = new NormalDistribution();
            return spot * dDiscount * Math.sqrt(T) * norm.op(d1);
        }
    }
}
