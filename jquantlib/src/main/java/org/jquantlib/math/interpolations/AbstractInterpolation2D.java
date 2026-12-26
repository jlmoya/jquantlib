/*
 Copyright (C) 2008 Richard Gomes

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
 Copyright (C) 2002, 2003, 2006 Ferdinando Ametrano
 Copyright (C) 2004, 2005, 2006, 2007 StatPro Italia srl

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.math.interpolations;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.matrixutilities.Matrix;

import java.util.stream.IntStream;

import static org.jquantlib.math.Closeness.isClose;
import static org.jquantlib.util.DataFormatters.number;

/**
 * Base class for 2-D interpolations.
 * <p>
 * Classes derived from this class will provide interpolated values from two sequences of length {@latex$ N } and
 * {@latex$ M }, representing the discretized values of the {@latex$ x } and {@latex$ y} variables, and a
 * {@latex$ N \times M } matrix representing the tabulated function values.
 *
 * @author Richard Gomes
 */
public class AbstractInterpolation2D implements Interpolation2D {

    /**
     * Implements multiple inheritance via delegate pattern to an inner class
     *
     * @see Extrapolator
     */
    private final DefaultExtrapolator delegatedExtrapolator = new DefaultExtrapolator();
    protected Impl impl_;

    @Override
    public boolean empty() /* @ReadOnly */ {
        return impl_ == null;
    }

    @Override
    public /*@Real*/ double op(final /*@Real*/ double x, final /*@Real*/ double y) /* @ReadOnly */ {
        return op(x, y, false);
    }

    @Override
    public /*@Real*/ double op(final /*@Real*/ double x, final /*@Real*/ double y,
            final boolean allowExtrapolation) /* @ReadOnly */ {
        checkRange(x, y, allowExtrapolation);
        return impl_.op(x, y);
    }

    @Override
    public /*@Real*/ double xMin() /* @ReadOnly */ {
        return impl_.xMin();
    }

    @Override
    public /*@Real*/ double xMax() /* @ReadOnly */ {
        return impl_.xMax();
    }

    @Override
    public /*@Real*/ double yMin() /* @ReadOnly */ {
        return impl_.yMin();
    }

    @Override
    public /*@Real*/ double yMax() /* @ReadOnly */ {
        return impl_.yMax();
    }

    @Override
    public double[] xValues() /* @ReadOnly */ {
        return impl_.xValues();
    }

    @Override
    public double[] yValues() /* @ReadOnly */ {
        return impl_.yValues();
    }

    @Override
    public Matrix zData() /* @ReadOnly */ {
        return impl_.zData();
    }

    @Override
    public int locateX(final double x) {
        return impl_.locateX(x);
    }

    @Override
    public int locateY(final double y) {
        return impl_.locateY(y);
    }

    @Override
    public boolean isInRange(final double x, final double y) /*@ReadOnly*/ {
        return impl_.isInRange(x, y);
    }

    //
    // protected methods
    //

    @Override
    public void update() {
        impl_.calculate();
    }

    //
    // implements Extrapolator
    //

    /**
     * This method verifies if
     * <li> extrapolation is enabled;</li>
     * <li> requested <i>x</i> is valid</li>
     *
     * @param x
     * @param extrapolate
     * @throws LibraryException    if extrapolation is not enabled.
     * @throws LibraryException if <i>x</i> is out of range
     */
    protected final void checkRange(final double x, final double y, final boolean extrapolate) /* @ReadOnly */ {
        if ( !(extrapolate || allowsExtrapolation() || isInRange(x, y)) ) {
            throw new LibraryException("interpolation range is [" + number(xMin()) + ", " + number(xMax()) + "] x ["
                    + number(yMin()) + ", " + number(yMax()) + "]: extrapolation at (" + number(x) + ", "
                    + number(y) + ") not allowed");
        }
    }

    @Override
    public final boolean allowsExtrapolation() {
        return delegatedExtrapolator.allowsExtrapolation();
    }

    @Override
    public void disableExtrapolation() {
        delegatedExtrapolator.disableExtrapolation();
    }

    @Override
    public void enableExtrapolation() {
        delegatedExtrapolator.enableExtrapolation();
    }

    //
    // protected inner classes
    //

    protected abstract class Impl {

        /**
         * @note Derived classes are responsible for initializing <i>vx</i>, <i>vy</i> and eventually <i>mz</i>
         */
        protected Array vx;

        /**
         * @note Derived classes are responsible for initializing <i>vx</i>, <i>vy</i> and eventually <i>mz</i>
         */
        protected Array vy;

        /**
         * @note Derived classes are responsible for initializing <i>vx</i>, <i>vy</i> and eventually <i>mz</i>
         */
        protected Matrix mz;

        //
        // protected constructors
        //

        protected Impl() {
            // nothing
        }

        protected Impl(final Array vx, final Array vy, final Matrix mz) {
            this.vx = vx;
            this.vy = vy;
            this.mz = mz;

            if ( !(vx.size() >= 2) ) {
                throw new LibraryException("not enough x points to interpolate: at least 2 required, " + vx.size()
                        + " provided");
            }
            if ( !(vy.size() >= 2) ) {
                throw new LibraryException("not enough y points to interpolate: at least 2 required, " + vy.size()
                        + " provided");
            }
        }

        //
        // final public methods
        //

        public double xMin() /* @ReadOnly */ {
            return vx.first();
        }

        public double xMax() /* @ReadOnly */ {
            return vx.last();
        }

        public double yMin() /* @ReadOnly */ {
            return vy.first();
        }

        public double yMax() /* @ReadOnly */ {
            return vy.last();
        }

        public double[] xValues() /* @ReadOnly */ {
            return IntStream.range(0, vx.size()).mapToDouble(vx::get).toArray();
        }

        public double[] yValues() /* @ReadOnly */ {
            return IntStream.range(0, vy.size()).mapToDouble(vy::get).toArray();
        }

        public Matrix zData() /* @ReadOnly */ {
            return new Matrix(mz);
        }

        public double op(final double x, final double y, final boolean allowExtrapolation) {
            checkRange(x, y, allowExtrapolation);
            return op(x, y);
        }

        public boolean isInRange(final double x, final double y) /*@ReadOnly*/ {
            QL.require(extraSafetyChecksX(), "unsorted x values");
            final double x1 = xMin(), x2 = xMax();
            final boolean xIsInrange = (x >= x1 && x <= x2) || isClose(x, x1) || isClose(x, x2);
            if ( !xIsInrange )
                return false;

            QL.require(extraSafetyChecksY(), "unsorted y values");
            final double y1 = yMin(), y2 = yMax();
            return (y >= y1 && y <= y2) || isClose(y, y1) || isClose(y, y2);
        }

        //
        // virtual public methods
        //

        public abstract double op(final double x, final double y) /* @ReadOnly */;

        public abstract void calculate();

        //
        // protected methods
        //

        protected int locateX(final double x) /* @ReadOnly */ {
            QL.require(extraSafetyChecksX(), "unsorted x values");
            if ( x < vx.first() )
                return 0;
            else if ( x > vx.last() )
                return vx.size() - 2;
            else
                // the last point is left out of the search, so that it belongs to the last interval
                return vx.upperBound(vx.begin(), vx.end() - 1, x) - 1;
        }

        protected int locateY(final double y) /* @ReadOnly */ {
            QL.require(extraSafetyChecksY(), "unsorted y values");
            if ( y < vy.first() )
                return 0;
            else if ( y > vy.last() )
                return vy.size() - 2;
            else
                return vy.upperBound(vy.begin(), vy.end() - 1, y) - 1;
        }

        //
        // private methods
        //

        private boolean extraSafetyChecksX() {
            if ( new Settings().isExtraSafetyChecks() ) {
                for ( int i = 0; i < vx.size() - 1; i++ ) {
                    if ( !(vx.get(i + 1) > vx.get(i)) )
                        return false;
                }
            }
            return true;
        }

        private boolean extraSafetyChecksY() {
            if ( new Settings().isExtraSafetyChecks() ) {
                for ( int i = 0; i < vy.size() - 1; i++ ) {
                    if ( !(vy.get(i + 1) > vy.get(i)) )
                        return false;
                }
            }
            return true;
        }

    }

}
