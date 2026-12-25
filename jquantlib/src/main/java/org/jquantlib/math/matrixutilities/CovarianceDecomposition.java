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
 Copyright (C) 2004, 2007, 2009 Ferdinando Ametrano
*/

package org.jquantlib.math.matrixutilities;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;

import static org.jquantlib.util.DataFormatters.number;
import static org.jquantlib.util.DataFormatters.ordinal;

/**
 * Covariance decomposition into correlation and variances.
 * <p>
 * Extracts the correlation matrix and the vector of variances out of the input covariance matrix.
 * <p>
 * Note: only the lower symmetric part of the covariance matrix is used.
 *
 * @author Jose Moya
 * @see "ql/math/matrixutilities/getcovariance.{hpp,cpp}" v1.42.1
 */
public class CovarianceDecomposition {

    private final double[] variances_;
    private final double[] stdDevs_;
    private final Matrix correlationMatrix_;

    public CovarianceDecomposition(final Matrix cov) {
        this(cov, 1.0e-12);
    }

    public CovarianceDecomposition(final Matrix cov, final double tolerance) {
        final int size = cov.rows();
        QL.require(size == cov.columns(),
                "input covariance matrix must be square, it is [" + size + "x" + cov.rows() + "]");

        this.variances_ = new double[size];
        this.stdDevs_ = new double[size];
        this.correlationMatrix_ = new Matrix(size, size);

        for ( int i = 0; i < size; ++i ) {
            variances_[i] = cov.get(i, i);
            stdDevs_[i] = Math.sqrt(variances_[i]);
            correlationMatrix_.set(i, i, 1.0);
            for ( int j = 0; j < i; ++j ) {
                if (!(Math.abs(cov.get(i, j) - cov.get(j, i)) <= tolerance)) {
                    throw new LibraryException("invalid covariance matrix:" + "\nc[" + i + ", " + j + "] = "
                            + number(cov.get(i, j)) + "\nc[" + j + ", " + i + "] = " + number(cov.get(j, i)));
                }
                final double rho = cov.get(i, j) / (stdDevs_[i] * stdDevs_[j]);
                correlationMatrix_.set(i, j, rho);
                correlationMatrix_.set(j, i, rho);
            }
        }
    }

    /** Covariances from standard deviations and correlations, with the C++ default tolerance. */
    public static Matrix getCovariance(final double[] stdDevs, final Matrix correlation) {
        return getCovariance(stdDevs, correlation, 1.0e-12);
    }

    /** Covariances from standard deviations and correlations, with the C++ default tolerance. */
    public static Matrix getCovariance(final Array stdDevs, final Matrix correlation) {
        final double[] s = new double[stdDevs.size()];
        for ( int i = 0; i < s.length; ++i ) {
            s[i] = stdDevs.get(i);
        }
        return getCovariance(s, correlation);
    }

    /**
     * Covariances from standard deviations and correlations. Mirrors the C++ function {@code getCovariance}
     * ({@code ql/math/matrixutilities/getcovariance.hpp}).
     *
     * @param tolerance how much the correlation matrix may differ from a symmetric one with ones on the diagonal
     */
    public static Matrix getCovariance(final double[] stdDevs, final Matrix correlation, final double tolerance) {
        final int size = stdDevs.length;
        QL.require(correlation.rows() == size, "dimension mismatch between volatilities (" + size
                + ") and correlation rows (" + correlation.rows() + ")");
        QL.require(correlation.columns() == size, "correlation matrix is not square: " + size + " rows and "
                + correlation.columns() + " columns");

        final Matrix covariance = new Matrix(size, size);
        for ( int i = 0; i < size; ++i ) {
            for ( int j = 0; j < i; ++j ) {
                if (!(Math.abs(correlation.get(i, j) - correlation.get(j, i)) <= tolerance)) {
                    throw new LibraryException("correlation matrix not symmetric:" + "\nc[" + i + "," + j + "] = "
                            + number(correlation.get(i, j)) + "\nc[" + j + "," + i + "] = "
                            + number(correlation.get(j, i)));
                }
                final double c = stdDevs[i] * stdDevs[j] * 0.5 * (correlation.get(i, j) + correlation.get(j, i));
                covariance.set(i, j, c);
                covariance.set(j, i, c);
            }
            if (!(Math.abs(correlation.get(i, i) - 1.0) <= tolerance)) {
                throw new LibraryException("invalid correlation matrix, diagonal element of the " + ordinal(i + 1) + " row is "
                        + number(correlation.get(i, i)) + " instead of 1.0");
            }
            covariance.set(i, i, stdDevs[i] * stdDevs[i]);
        }
        return covariance;
    }

    /** @return the variances array */
    public double[] variances() {
        return variances_;
    }

    /** @return the standard-deviations array */
    public double[] standardDeviations() {
        return stdDevs_;
    }

    /** @return the correlation matrix */
    public Matrix correlationMatrix() {
        return correlationMatrix_;
    }
}
