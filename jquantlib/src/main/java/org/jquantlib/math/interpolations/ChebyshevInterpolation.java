/*
 Copyright (C) 2021 Klaus Spanderen
 Copyright (C) 2026 JQuantLib migration contributors.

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

package org.jquantlib.math.interpolations;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.transcendental.JQuantMath;

import java.util.stream.DoubleStream;

/**
 * Chebyshev interpolation between discrete Chebyshev nodes.
 *
 * <p>Java port of {@code ql/math/interpolations/chebyshevinterpolation.hpp/.cpp} (QuantLib v1.44.1).
 *
 * <p>Reference: S.A. Sarra, <i>Chebyshev Interpolation: An Interactive Tour</i>.
 *
 * <p>This is the barycentric {@link LagrangeInterpolation} over the Chebyshev nodes; C++ instantiates
 * {@code detail::LagrangeInterpolationImpl} for them.
 *
 * <p>Two flavours of Chebyshev nodes are supported:
 * <ul>
 *   <li>{@link PointsType#FirstKind}: {@code t_i = -cos((i + 0.5) * pi / n)},
 *       {@code i = 0..n-1}.</li>
 *   <li>{@link PointsType#SecondKind}: {@code t_i = -cos(i * pi / (n - 1))},
 *       {@code i = 0..n-1} (includes the endpoints {@code -1, +1}).</li>
 * </ul>
 */
public class ChebyshevInterpolation extends LagrangeInterpolation {

    /**
     * Construct from an array of y-values; nodes are generated automatically (second-kind by default to match the C++
     * constructor's default argument).
     */
    public ChebyshevInterpolation(final double[] y) {
        this(y, PointsType.SecondKind);
    }

    /** Construct from an array of y-values with the given node flavour. */
    public ChebyshevInterpolation(final double[] y, final PointsType pointsType) {
        super(nodes(y.length, pointsType), y);
    }

    /**
     * Construct by sampling {@code f} at the {@code n} Chebyshev nodes (second-kind by default).
     */
    public ChebyshevInterpolation(final int n, final Ops.DoubleOp f) {
        this(n, f, PointsType.SecondKind);
    }

    /** Construct by sampling {@code f} at the {@code n} Chebyshev nodes. */
    public ChebyshevInterpolation(final int n, final Ops.DoubleOp f, final PointsType pointsType) {
        this(DoubleStream.of(nodes(n, pointsType)).map(f::op).toArray(), pointsType);
    }

    /**
     * Static helper: generate the {@code n} Chebyshev nodes of the given flavour, on the interval {@code [-1, +1]}.
     */
    public static double[] nodes(final int n, final PointsType pointsType) {
        final double[] t = new double[n];
        switch ( pointsType ) {
        case FirstKind:
            for ( int i = 0; i < n; ++i ) {
                t[i] = -JQuantMath.cos((i + 0.5) * Math.PI / n);
            }
            break;
        case SecondKind:
            for ( int i = 0; i < n; ++i ) {
                t[i] = -JQuantMath.cos(i * Math.PI / (n - 1));
            }
            break;
        default:
            throw new LibraryException("unknonw Chebyshev interpolation points type");
        }
        return t;
    }

    /** Replace the y-values in-place; the new array must have the same length. */
    public void updateY(final double[] y) {
        QL.require(y.length == impl.vy.size(), "interpolation override has the wrong length");
        for ( int i = 0; i < y.length; ++i ) {
            impl.vy.set(i, y[i]);
        }
    }

    /** Return the Chebyshev nodes for this interpolation (a defensive copy). */
    public double[] nodes() {
        return xValues();
    }

    /** Chebyshev node flavour. */
    public enum PointsType {
        /** First-kind nodes: zeros of the Chebyshev polynomial T_n. */
        FirstKind,
        /** Second-kind nodes: extrema of T_{n-1} (includes -1 and +1). */
        SecondKind
    }
}
