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
 Copyright (C) 2002, 2003 Ferdinando Ametrano
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2003, 2004, 2005, 2006 StatPro Italia srl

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
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.util.DataFormatters;

import java.util.stream.IntStream;

import static org.jquantlib.math.Closeness.isClose;

/**
 * Abstract base class for 1-D interpolations.
 * <p>
 * Classes derived from this class will provide interpolated values from two sequences of equal length, representing
 * discretized values of a variable and a function of the former, respectively.
 *
 * @author Richard Gomes
 */
public abstract class AbstractInterpolation implements Interpolation {

    /**
     * Implements multiple inheritance via delegate pattern to an inner class
     *
     * @see Extrapolator
     */
    private final DefaultExtrapolator delegatedExtrapolator = new DefaultExtrapolator();
    protected Impl impl;

    @Override
    public boolean empty() /* @ReadOnly */ {
        return impl == null;
    }

    @Override
    public /*@Real*/ double op(final /*@Real*/ double x) /* @ReadOnly */ {
        return op(x, false);
    }

    @Override
    public /*@Real*/ double op(final /*@Real*/ double x, final boolean allowExtrapolation) /* @ReadOnly */ {
        checkRange(x, allowExtrapolation);
        return impl.op(x);
    }

    @Override
    public /*@Real*/ double primitive(final /*@Real*/ double x) /* @ReadOnly */ {
        return primitive(x, false);
    }

    @Override
    public /*@Real*/ double primitive(final /*@Real*/ double x, final boolean allowExtrapolation) /* @ReadOnly */ {
        checkRange(x, allowExtrapolation);
        return impl.primitive(x);
    }

    @Override
    public /*@Real*/ double derivative(final /*@Real*/ double x) /* @ReadOnly */ {
        return derivative(x, false);
    }

    @Override
    public /*@Real*/ double derivative(final /*@Real*/ double x, final boolean allowExtrapolation) /* @ReadOnly */ {
        checkRange(x, allowExtrapolation);
        return impl.derivative(x);
    }

    @Override
    public /*@Real*/ double secondDerivative(final /*@Real*/ double x) /* @ReadOnly */ {
        return secondDerivative(x, false);
    }

    @Override
    public /*@Real*/ double secondDerivative(final /*@Real*/ double x,
            final boolean allowExtrapolation) /* @ReadOnly */ {
        checkRange(x, allowExtrapolation);
        return impl.secondDerivative(x);
    }

    @Override
    public /*@Real*/ double xMin() /* @ReadOnly */ {
        return impl.xMin();
    }

    @Override
    public /*@Real*/ double xMax() /* @ReadOnly */ {
        return impl.xMax();
    }

    @Override
    public double[] xValues() /* @ReadOnly */ {
        return impl.xValues();
    }

    @Override
    public double[] yValues() /* @ReadOnly */ {
        return impl.yValues();
    }

    @Override
    public boolean isInRange(final /*@Real*/ double x) /* @ReadOnly */ {
        return impl.isInRange(x);
    }

    //
    // protected methods
    //

    @Override
    public void update() {
        impl.update();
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
    protected final void checkRange(final double x, final boolean extrapolate) /* @ReadOnly */ {
        if ( !(extrapolate || allowsExtrapolation() || impl.isInRange(x)) ) {
            throw new LibraryException("interpolation range is [" + DataFormatters.number(xMin()) + ", "
                    + DataFormatters.number(xMax()) + "]: extrapolation at " + DataFormatters.number(x)
                    + " not allowed");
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
         * @note Derived classes are responsible for initializing <i>vx</i> and <i>vy</i>
         */
        protected Array vx;

        /**
         * @note Derived classes are responsible for initializing <i>vx</i> and <i>vy</i>
         */
        protected Array vy;

        protected Impl(final Array vx, final Array vy) {
            this(vx, vy, 2);
        }

        /**
         * Mirrors C++ {@code Interpolation::templateImpl} constructor that accepts a {@code requiredPoints} count.
         * Subclasses such as {@link BackwardFlatInterpolation} (C++ {@code BackwardFlat::requiredPoints == 1}) can pass
         * {@code 1} to permit single-point interpolation.
         */
        protected Impl(final Array vx, final Array vy, final int requiredPoints) {
            this.vx = vx;
            this.vy = vy;

            if ( !(vx.size() >= requiredPoints) ) {
                throw new LibraryException("not enough points to interpolate: at least " + requiredPoints
                        + " required, " + vx.size() + " provided");
            }
        }

        //
        // final public methods
        //

        public final double xMin() /* @ReadOnly */ {
            return vx.first();
        }

        public final double xMax() /* @ReadOnly */ {
            return vx.last();
        }

        public double[] xValues() /* @ReadOnly */ {
            return IntStream.range(0, vx.size()).mapToDouble(vx::get).toArray();
        }

        public double[] yValues() /* @ReadOnly */ {
            return IntStream.range(0, vx.size()).mapToDouble(vy::get).toArray();
        }

        public final boolean isInRange(final double x) {
            QL.require(extraSafetyChecks(), "unsorted x values");
            final double x1 = xMin(), x2 = xMax();
            return (x >= x1 && x <= x2) || isClose(x, x1) || isClose(x, x2);
        }

        public final double op(final double x, final boolean allowExtrapolation) {
            checkRange(x, allowExtrapolation);
            return op(x);
        }

        public final double primitive(final double x, final boolean allowExtrapolation) {
            checkRange(x, allowExtrapolation);
            return primitive(x);
        }

        public final double derivative(final double x, final boolean allowExtrapolation) {
            checkRange(x, allowExtrapolation);
            return derivative(x);
        }

        public final double secondDerivative(final double x, final boolean allowExtrapolation) {
            checkRange(x, allowExtrapolation);
            return secondDerivative(x);
        }

        //
        // virtual public methods
        //

        public abstract void update();

        public abstract double op(final double x) /* @ReadOnly */;

        public abstract double primitive(final double x) /* @ReadOnly */;

        public abstract double derivative(final double x) /* @ReadOnly */;

        public abstract double secondDerivative(final double x) /* @ReadOnly */;

        //
        // protected methods
        //

        protected int locate(final double x) /* @ReadOnly */ {
            QL.require(extraSafetyChecks(), "unsorted x values");
            if ( x < vx.first() )
                return 0;
            else if ( x > vx.last() )
                return vx.size() - 2;
            else {
                //return vx.upperBound(x)-1;
                final int ub = vx.upperBound(vx.begin(), vx.end() - 1, x) - 1;
                return ub;
            }
        }

        //
        // private methods
        //

        private boolean extraSafetyChecks() {
            if ( new Settings().isExtraSafetyChecks() ) {
                for ( int i = 0; i < vx.size() - 1; i++ ) {
                    if ( !(vx.get(i + 1) > vx.get(i)) )
                        return false;
                }
            }
            return true;
        }

    }

    protected class LogInterpolationImpl extends Impl {

        private final Array logY_;
        private final Interpolation interpolation_;

        public LogInterpolationImpl(final Array vx, final Array vy, final Interpolation.Interpolator factory) {
            super(vx, vy, factory.requiredPoints());
            this.logY_ = new Array(vx.size());
            this.interpolation_ = Interpolation.interpolateWithoutUpdate(factory, vx, logY_);
        }

        @Override
        public void update() {
            for ( int i = 0; i < logY_.size(); i++ ) {
                if ( !(vy.get(i) > 0.0) ) {
                    throw new LibraryException(
                            "invalid value (" + DataFormatters.number(vy.get(i)) + ") at index " + i);
                }
                logY_.set(i, JQuantMath.log(vy.get(i)));
            }
            interpolation_.update();
        }

        @Override
        public double op(final double x) /* @ReadOnly */ {
            return JQuantMath.exp(interpolation_.op(x, true));
        }

        /**
         * Faithful port of C++ {@code LogInterpolation::primitive}
         * (loginterpolation.hpp:389-390) which is
         * {@code QL_FAIL("LogInterpolation primitive not implemented")}.
         * The exp-of-linear primitive has no closed form and is not used
         * by any QuantLib pricing path.
         */
        @Override
        public double primitive(final double x) /* @ReadOnly */ {
            throw new LibraryException("LogInterpolation primitive not implemented");
        }

        @Override
        public double derivative(final double x) /* @ReadOnly */ {
            return op(x) * interpolation_.derivative(x, true);
        }

        @Override
        public double secondDerivative(final double x) /* @ReadOnly */ {
            return derivative(x) * interpolation_.derivative(x, true) + op(x) * interpolation_.secondDerivative(x,
                    true);
        }
    }

}
