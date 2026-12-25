/*
 Copyright (C) 2008 Srinivas Hasti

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

package org.jquantlib.methods.finitedifferences;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.matrixutilities.Array;

import static org.jquantlib.util.DataFormatters.number;

/**
 * @author Srinivas Hasti
 * @author Tim Swetonic
 */
@SuppressWarnings("unchecked")
public class TridiagonalOperator implements Operator {

    protected TimeSetter timeSetter;
    protected Array lowerDiagonal;
    protected Array diagonal;
    protected Array upperDiagonal;

    /** An operator without rows. */
    public TridiagonalOperator() {
        this(0);
    }

    public TridiagonalOperator(final int size) {
        if ( size >= 2 ) {
            this.lowerDiagonal = new Array(size - 1);
            this.diagonal = new Array(size);
            this.upperDiagonal = new Array(size - 1);
        } else if ( size == 0 ) {
            this.lowerDiagonal = new Array(0);
            this.diagonal = new Array(0);
            this.upperDiagonal = new Array(0);
        } else {
            throw new LibraryException(
                    "invalid size (" + size + ") for tridiagonal operator (must be null or >= 2)");
        }
    }

    public TridiagonalOperator(final Array ldiag, final Array diag, final Array udiag) {
        final int n = diag.size();
        QL.require(ldiag.size() == n - 1,
                "low diagonal vector of size " + ldiag.size() + " instead of " + (n - 1));
        QL.require(udiag.size() == n - 1,
                "high diagonal vector of size " + udiag.size() + " instead of " + (n - 1));
        this.lowerDiagonal = ldiag.clone();
        this.diagonal = diag.clone();
        this.upperDiagonal = udiag.clone();
    }

    public TridiagonalOperator(final TridiagonalOperator t) {
        this.diagonal = t.diagonal().clone();
        this.upperDiagonal = t.upperDiagonal().clone();
        this.lowerDiagonal = t.lowerDiagonal().clone();
        this.timeSetter = t.getTimeSetter();
    }

    public void setFirstRow(final double b, final double c) {
        diagonal.set(0, b);
        upperDiagonal.set(0, c);
    }

    public void setMidRow(final int size, final double a, final double b, final double c) {

        QL.require(size >= 1 && size <= size() - 2, "out of range in TridiagonalSystem::setMidRow");

        lowerDiagonal.set(size - 1, a);
        diagonal.set(size, b);
        upperDiagonal.set(size, c);

    }

    public void setMidRows(final double a, final double b, final double c) {
        for ( int i = 1; i <= size() - 2; i++ ) {
            lowerDiagonal.set(i - 1, a);
            diagonal.set(i, b);
            upperDiagonal.set(i, c);
        }
    }

    public void setLastRow(final double a, final double b) {
        lowerDiagonal.set(size() - 2, a);
        diagonal.set(size() - 1, b);
    }

    public final Array lowerDiagonal() {
        return lowerDiagonal;
    }

    public final Array diagonal() {
        return diagonal;
    }

    public final Array upperDiagonal() {
        return upperDiagonal;
    }

    public TimeSetter getTimeSetter() {
        return this.timeSetter;
    }

    //
    // implements Operator
    //

    @Override
    public int size() {
        return diagonal.size();
    }

    @Override
    public boolean isTimeDependent() {
        return timeSetter != null;
    }

    @Override
    public void setTime(final double t) {
        if ( timeSetter != null ) {
            timeSetter.setTime(t, this);
        }
    }

    @Override
    public Operator add(final Operator op) {
        final TridiagonalOperator D = (TridiagonalOperator) op;
        final Array low = lowerDiagonal.add(D.lowerDiagonal);
        final Array mid = diagonal.add(D.diagonal);
        final Array high = upperDiagonal.add(D.upperDiagonal);
        return new TridiagonalOperator(low, mid, high);
    }

    @Override
    public Operator subtract(final Operator op) {
        final TridiagonalOperator D = (TridiagonalOperator) op;
        final Array low = lowerDiagonal.sub(D.lowerDiagonal);
        final Array mid = diagonal.sub(D.diagonal);
        final Array high = upperDiagonal.sub(D.upperDiagonal);
        return new TridiagonalOperator(low, mid, high);
    }

    @Override
    public Operator multiply(final double a) {
        final Array low = lowerDiagonal.mul(a);
        final Array mid = diagonal.mul(a);
        final Array high = upperDiagonal.mul(a);
        return new TridiagonalOperator(low, mid, high);
    }

    //
    //    @Override
    //    public Operator add(final Operator op1, final Operator op2) {
    //        TridiagonalOperator D1 = (TridiagonalOperator) op1;
    //        TridiagonalOperator D2 = (TridiagonalOperator) op2;
    //        Array low  = D1.lowerDiagonal.add(D2.lowerDiagonal());
    //        Array mid  = D1.diagonal.add(D2.diagonal());
    //        Array high = D1.upperDiagonal.add(D2.upperDiagonal());
    //        return new TridiagonalOperator(low, mid, high);
    //    }
    //
    //    @Override
    //    public Operator subtract(final Operator op1, final Operator op2) {
    //        TridiagonalOperator D1 = (TridiagonalOperator) op1;
    //        TridiagonalOperator D2 = (TridiagonalOperator) op2;
    //        Array low  = D1.lowerDiagonal.sub(D2.lowerDiagonal);
    //        Array mid  = D1.diagonal.sub(D2.diagonal);
    //        Array high = D1.upperDiagonal.sub(D2.upperDiagonal);
    //        return new TridiagonalOperator(low, mid, high);
    //    }
    //
    //    @Override
    //    public Operator multiply(final double a, final Operator op) {
    //        TridiagonalOperator D = (TridiagonalOperator) op;
    //        Array low = D.lowerDiagonal;
    //        low.mul(a);
    //        Array mid = D.diagonal;
    //        mid.mul(a);
    //        Array high = D.upperDiagonal;
    //        high.mul(a);
    //        return new TridiagonalOperator(low, mid, high);
    //    }
    //
    //    @Override
    //    public Operator multiply(final Operator D, double a) {
    //		return multiply(a, D);
    //	}
    //
    //    @Override
    //	public Operator divide(final Operator op, double a) {
    //		TridiagonalOperator D = (TridiagonalOperator) op;
    //		Array low = D.lowerDiagonal;
    //		low.div(a);
    //		Array mid = D.diagonal;
    //		mid.div(a);
    //		Array high = D.upperDiagonal;
    //		low.div(a);
    //		return new TridiagonalOperator(low, mid, high);
    //	}

    /**
     * Solve linear system with SOR (Successive Over-Relaxation) approach.
     * <p>
     * Java port of QuantLib v1.42.1 {@code ql/methods/finitedifferences/tridiagonaloperator.cpp}
     * {@code Array TridiagonalOperator::SOR(const Array& rhs, Real tol) const}. Uses fixed relaxation factor omega=1.5
     * and iteration cap 100000 (mirrors C++ exactly).
     */
    public final Array SOR(final Array rhs, final double tol) {
        QL.require(size() != 0, "uninitialized TridiagonalOperator");
        QL.require(rhs.size() == size(), "rhs vector of size " + rhs.size() + " instead of " + size());

        // initial guess: clone rhs so caller's rhs is not mutated
        // (C++ uses `Array result = rhs;` which is a value-copy)
        final Array result = rhs.clone();

        // solve tridiagonal system with SOR technique
        final double omega = 1.5;
        double err = 2.0 * tol;
        double temp;
        int i = 0;
        for ( int sorIteration = 0; err > tol; ++sorIteration ) {
            if ( sorIteration >= 100000 ) {
                throw new LibraryException(
                        "tolerance (" + number(tol) + ") not reached in " + sorIteration + " iterations. "
                                + "The error still is " + number(err));
            }

            temp = omega * (rhs.first() - upperDiagonal.first() * result.get(1) - diagonal.first() * result.first())
                    / diagonal.first();
            err = temp * temp;
            result.set(0, result.first() + temp);

            for ( i = 1; i < size() - 1; ++i ) {
                temp = omega * (rhs.get(i) - upperDiagonal.get(i) * result.get(i + 1) - diagonal.get(i) * result.get(i)
                        - lowerDiagonal.get(i - 1) * result.get(i - 1)) / diagonal.get(i);
                err += temp * temp;
                result.set(i, result.get(i) + temp);
            }

            // i == size() - 1 here (last row)
            temp = omega * (rhs.get(i) - diagonal.get(i) * result.get(i) - lowerDiagonal.get(i - 1) * result.get(i - 1))
                    / diagonal.get(i);
            err += temp * temp;
            result.set(i, result.get(i) + temp);
        }

        return result;
    }

    /**
     * Solve linear system for a given right-hand side, writing into the supplied {@code result} array (no allocation).
     * <p>
     * Java port of QuantLib v1.42.1 {@code void TridiagonalOperator::solveFor( const Array& rhs, Array& result) const}.
     * As in C++, {@code rhs} and {@code result} may alias (the same Array); in that case {@code rhs} is effectively
     * overwritten.
     */
    public final void solveFor(final Array rhs, final Array result) {
        QL.require(size() != 0, "uninitialized TridiagonalOperator");
        QL.require(rhs.size() == size(), "rhs vector of size " + rhs.size() + " instead of " + size());

        final Array tmp = new Array(size());

        double bet = diagonal.first();
        if ( Closeness.isClose(bet, 0.0) ) {
            throw new LibraryException("diagonal's first element (" + number(bet) + ") cannot be close to zero");
        }
        result.set(0, rhs.first() / bet);
        int j;
        for ( j = 1; j <= size() - 1; ++j ) {
            tmp.set(j, upperDiagonal.get(j - 1) / bet);
            bet = diagonal.get(j) - lowerDiagonal.get(j - 1) * tmp.get(j);
            QL.ensure(!Closeness.isClose(bet, 0.0), "division by zero");
            result.set(j, (rhs.get(j) - lowerDiagonal.get(j - 1) * result.get(j - 1)) / bet);
        }
        // cannot be j>=0 with Size j
        for ( j = size() - 2; j > 0; --j ) {
            result.set(j, result.get(j) - tmp.get(j + 1) * result.get(j + 1));
        }
        result.set(0, result.first() - tmp.get(1) * result.get(1));
    }

    /**
     * Identity instance
     */
    @Override
    public TridiagonalOperator identity(final int size) {
        final TridiagonalOperator I = new TridiagonalOperator(new Array(size - 1),         // lower diagonal
                new Array(size).fill(1.0), // diagonal
                new Array(size - 1));        // upper diagonal
        return I;
    }

    @Override
    public void swap(final Operator from) {
        final TridiagonalOperator D = (TridiagonalOperator) from;
        this.diagonal.swap(D.diagonal);
        this.lowerDiagonal.swap(D.lowerDiagonal);
        this.upperDiagonal.swap(D.upperDiagonal);
        // swaps TimeSetter
        final TimeSetter tmpTimeSetter = this.timeSetter;
        this.timeSetter = D.timeSetter;
        D.timeSetter = tmpTimeSetter;
    }

    //	// CODE REVIEW: This doesn't look right, L1 and temp will be pointing to
    //	// same reference ??
    //    @Override
    //	public void swap(Operator op1, Operator op2) {
    //		TridiagonalOperator L1 = (TridiagonalOperator) op1;
    //		TridiagonalOperator temp = L1;
    //		L1.swap(op2);
    //		op2.swap(temp);
    //	}

    @Override
    public Array applyTo(final Array v) /*@ReadOnly*/ {
        QL.require(size() != 0, "uninitialized TridiagonalOperator");
        QL.require(v.size() == size(), "vector of the wrong size " + v.size() + " instead of " + size());

        // result = diagonal * v
        final Array result = this.diagonal.mul(v);

        // matricial product
        double d = result.get(0) + (this.upperDiagonal.get(0) * v.get(1));
        result.set(0, d);
        for ( int j = 1; j <= size() - 2; j++ ) {
            d = result.get(j) + (lowerDiagonal.get(j - 1) * v.get(j - 1)) + (upperDiagonal.get(j) * v.get(j + 1));
            result.set(j, d);
        }
        d = result.get(size() - 1) + (lowerDiagonal.get(size() - 2) * v.get(size() - 2));
        result.set(size() - 1, d);

        return result;
    }

    /**
     * Solve linear system for a given right-hand side
     */
    @Override
    public final Array solveFor(final Array rhs) {
        final Array result = new Array(rhs.size());
        solveFor(rhs, result);
        return result;
    }

    @Override
    public final double[] solveFor(final double[] rhs) {
        final Array solved = solveFor(new Array(rhs));
        final double[] result = new double[rhs.length];
        for ( int i = 0; i < result.length; ++i ) {
            result[i] = solved.get(i);
        }
        return result;
    }

    /*public Operator assign(Operator d) {
		swap(d);
		return this;
	}*/

    //
    // public static inner interfaces
    //

    public interface TimeSetter {
        void setTime(double t, TridiagonalOperator l);
    }

}
