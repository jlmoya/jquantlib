/*
 Copyright (C) 2026 Jose Moya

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
 Copyright (C) 2006, 2007 Ferdinando Ametrano
 Copyright (C) 2006 Cristina Duminuco
 Copyright (C) 2007 Giorgio Facchinetti
*/

package org.jquantlib.termstructures.volatility;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.AbcdMathFunction;
import org.jquantlib.math.transcendental.JQuantMath;

import static org.jquantlib.math.Closeness.isClose;
import static org.jquantlib.util.DataFormatters.number;

/**
 * Abcd functional form for instantaneous volatility (Rebonato's form): {@code f(T-t) = (a + b(T-t)) exp(-c(T-t)) + d}.
 *
 * <p>Java port of {@code ql/termstructures/volatility/abcd.{hpp,cpp}} (QuantLib v1.44.1).
 */
public class AbcdFunction extends AbcdMathFunction {

    public AbcdFunction() {
        this(-0.06, 0.17, 0.54, 0.17);
    }

    public AbcdFunction(final double a, final double b, final double c, final double d) {
        super(a, b, c, d);
    }

    /** The largest volatility, see {@link #maximumValue()}. */
    public double maximumVolatility() {
        return maximumValue();
    }

    /** {@code f(0)}. */
    public double shortTermVolatility() {
        return op(0.0);
    }

    /** {@code f(inf)}. */
    public double longTermVolatility() {
        return longTermValue();
    }

    /** Instantaneous covariance {@code f(T-t) f(S-t)} at time t between T-fixing and S-fixing rates. */
    public double covariance(final double t, final double T, final double S) {
        return op(T - t) * op(S - t);
    }

    /** Integral of the instantaneous covariance between T-fixing and S-fixing rates from t1 to t2. */
    public double covariance(final double t1, final double t2, final double T, final double S) {
        if ( !(t1 <= t2) ) {
            throw new LibraryException("integrations bounds (" + number(t1) + "," + number(t2)
                    + ") are in reverse order");
        }
        double cutOff = Math.min(S, T);
        if ( t1 >= cutOff ) {
            return 0.0;
        }
        cutOff = Math.min(t2, cutOff);
        return primitive(cutOff, T, S) - primitive(t1, T, S);
    }

    /** Average volatility of the T-fixing rate in [tMin, tMax]. */
    public double volatility(final double tMin, final double tMax, final double T) {
        if ( tMax == tMin ) {
            return instantaneousVolatility(tMax, T);
        }
        QL.require(tMax > tMin, "tMax must be > tMin");
        return Math.sqrt(variance(tMin, tMax, T) / (tMax - tMin));
    }

    /** Variance of the T-fixing rate between tMin and tMax. */
    public double variance(final double tMin, final double tMax, final double T) {
        return covariance(tMin, tMax, T, T);
    }

    /** Instantaneous volatility {@code f(T-u)} of the T-fixing rate at time u. */
    public double instantaneousVolatility(final double u, final double T) {
        return Math.sqrt(instantaneousVariance(u, T));
    }

    /** Instantaneous variance {@code f(T-u) f(T-u)} of the T-fixing rate at time u. */
    public double instantaneousVariance(final double u, final double T) {
        return instantaneousCovariance(u, T, T);
    }

    /** Instantaneous covariance {@code f(T-u) f(S-u)} at time u between T-fixing and S-fixing rates. */
    public double instantaneousCovariance(final double u, final double T, final double S) {
        return op(T - u) * op(S - u);
    }

    /** Indefinite integral {@code int f(T-t) f(S-t) dt} at time t. */
    public double primitive(final double t, final double T, final double S) {
        if ( T < t || S < t )
            return 0.0;

        if ( isClose(c_, 0.0) ) {
            final double v = a_ + d_;
            return t * (v * v + v * b_ * S + v * b_ * T - v * b_ * t + b_ * b_ * S * T - 0.5 * b_ * b_ * t * (S + T)
                    + b_ * b_ * t * t / 3.0);
        }

        final double k1 = JQuantMath.exp(c_ * t);
        final double k2 = JQuantMath.exp(c_ * S);
        final double k3 = JQuantMath.exp(c_ * T);

        return (b_ * b_ * (-1 - 2 * c_ * c_ * S * T - c_ * (S + T) + k1 * k1 * (1 + c_ * (S + T - 2 * t)
                + 2 * c_ * c_ * (S - t) * (T - t))) + 2 * c_ * c_ * (2 * d_ * a_ * (k2 + k3) * (k1 - 1) + a_ * a_ * (
                k1 * k1 - 1) + 2 * c_ * d_ * d_ * k2 * k3 * t) + 2 * b_ * c_ * (
                a_ * (-1 - c_ * (S + T) + k1 * k1 * (1 + c_ * (S + T - 2 * t))) - 2 * d_ * (
                        k3 * (1 + c_ * S) + k2 * (1 + c_ * T) - k1 * k3 * (1 + c_ * (S - t)) - k1 * k2 * (1 + c_ * (T
                                - t))))) / (4 * c_ * c_ * c_ * k2 * k3);
    }
}
