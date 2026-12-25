/*
 Copyright (C) 2012 Peter Caspers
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

package org.jquantlib.methods.finitedifferences.utilities;

import org.jquantlib.QL;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.methods.finitedifferences.meshers.FdmMesher;
import org.jquantlib.methods.finitedifferences.operators.FdmLinearOp;

import java.util.function.DoubleFunction;
import java.util.function.DoubleUnaryOperator;

/**
 * Time-dependent Dirichlet boundary condition for the Fdm framework.
 * <p>
 * Java port of v1.42.1 {@code ql/methods/finitedifferences/utilities/fdmtimedepdirichletboundary.{hpp,cpp}}.
 *
 * <p>A function of the time gives either one value for all the cells on the side of the boundary, or a value for each
 * of them.
 *
 * @author Phase 2m Track C port
 */
public class FdmTimeDepDirichletBoundary implements BoundaryCondition< FdmLinearOp > {

    private final int[] indices_;
    private final DoubleUnaryOperator valueOnBoundary_;
    private final DoubleFunction< Array > valuesOnBoundary_;
    private Array values_;

    /**
     * Scalar-valued boundary condition: all boundary cells get the same value at each time step.
     */
    public FdmTimeDepDirichletBoundary(final FdmMesher mesher, final DoubleUnaryOperator valueOnBoundary,
            final int direction, final Side side) {
        this(new FdmIndicesOnBoundary(mesher.layout(), direction, side).getIndices(), valueOnBoundary, null);
    }

    private FdmTimeDepDirichletBoundary(final int[] indices, final DoubleUnaryOperator valueOnBoundary,
            final DoubleFunction< Array > valuesOnBoundary) {
        this.indices_ = indices;
        this.valueOnBoundary_ = valueOnBoundary;
        this.valuesOnBoundary_ = valuesOnBoundary;
        this.values_ = new Array(indices.length);
    }

    /** A boundary where every cell has a value of its own: the function gives one for each of them. */
    public static FdmTimeDepDirichletBoundary withValuesAlong(final FdmMesher mesher,
            final DoubleFunction< Array > valuesOnBoundary, final int direction, final Side side) {
        return new FdmTimeDepDirichletBoundary(
                new FdmIndicesOnBoundary(mesher.layout(), direction, side).getIndices(), null, valuesOnBoundary);
    }

    @Override
    public void setTime(final double t) {
        if ( valueOnBoundary_ != null ) {
            values_.fill(valueOnBoundary_.applyAsDouble(t));
        } else if ( valuesOnBoundary_ != null ) {
            values_ = valuesOnBoundary_.apply(t);
        } else {
            throw new LibraryException("no boundary values defined");
        }
    }

    @Override
    public void applyBeforeApplying(final FdmLinearOp op) {
        // no-op
    }

    @Override
    public void applyBeforeSolving(final FdmLinearOp op, final Array rhs) {
        // no-op
    }

    @Override
    public void applyAfterApplying(final Array a) {
        QL.require(indices_.length == values_.size(), "values on boundary size (" + values_.size()
                + ") does not match hypersurface size (" + indices_.length + ")");
        for ( int i = 0; i < indices_.length; ++i ) {
            a.set(indices_[i], values_.get(i));
        }
    }

    @Override
    public void applyAfterSolving(final Array a) {
        applyAfterApplying(a);
    }
}
