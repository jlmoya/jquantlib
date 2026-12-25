/*
Copyright (C)
2009 Ueli Hofstetter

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

package org.jquantlib.model.equity;

import org.jquantlib.math.optimization.BoundaryConstraint;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.model.NullParameter;
import org.jquantlib.processes.HestonProcess;

/**
 *
 * @author Ueli Hofstetter
 *
 */
public class BatesDoubleExpModel extends HestonModel {

    public BatesDoubleExpModel(final HestonProcess process) {
        this(process, 0.1, 0.1, 0.1, 0.5);
    }

    public BatesDoubleExpModel(final HestonProcess process, final double lambda, final double nuUp, final double nuDown,
            final double p) {
        super(process);
        // Match C++ arguments_.resize(9): extend by 4 NullParameter slots.
        while ( arguments_.size() < 9 ) {
            arguments_.add(new NullParameter());
        }
        arguments_.set(5, new ConstantParameter(p, new BoundaryConstraint(0.0, 1.0)));
        arguments_.set(6, new ConstantParameter(nuDown, new PositiveConstraint()));
        arguments_.set(7, new ConstantParameter(nuUp, new PositiveConstraint()));
        arguments_.set(8, new ConstantParameter(lambda, new PositiveConstraint()));

    }

    public BatesDoubleExpModel(final HestonProcess process, final double lambda) {
        this(process, lambda, 0.1, 0.1, 0.5);
    }

    public BatesDoubleExpModel(final HestonProcess process, final double lambda, final double nuUp) {
        this(process, lambda, nuUp, 0.1, 0.5);
    }

    public BatesDoubleExpModel(final HestonProcess process, final double lambda, final double nuUp,
            final double nuDown) {
        this(process, lambda, nuUp, nuDown, 0.5);
    }

    public double p() {
        return arguments_.get(5).get(0.0);
    }

    public double nuDown() {
        return arguments_.get(6).get(0.0);
    }

    public double nuUp() {
        return arguments_.get(7).get(0.0);
    }

    public double lambda() {
        return arguments_.get(8).get(0.0);
    }

    public static class BatesDoubleExpDetJumpModel extends BatesDoubleExpModel {
        public BatesDoubleExpDetJumpModel(final HestonProcess process, final double lambda, final double nuUp,
                final double nuDown, final double p, final double kappaLambda, final double thetaLambda) {
            super(process, lambda, nuUp, nuDown, p);
            // Match C++ arguments_.resize(11): extend by 2 NullParameter slots.
            while ( arguments_.size() < 11 ) {
                arguments_.add(new NullParameter());
            }
            arguments_.set(9, new ConstantParameter(kappaLambda, new PositiveConstraint()));
            arguments_.set(10, new ConstantParameter(thetaLambda, new PositiveConstraint()));

        }

        public BatesDoubleExpDetJumpModel(final HestonProcess process, final double lambda) {
            this(process, lambda, 0.1, 0.1, 0.5, 1.0, 0.1);
        }

        public BatesDoubleExpDetJumpModel(final HestonProcess process, final double lambda, final double nuUp) {
            this(process, lambda, nuUp, 0.1, 0.5, 1.0, 0.1);
        }

        public BatesDoubleExpDetJumpModel(final HestonProcess process, final double lambda, final double nuUp,
                final double nuDown) {
            this(process, lambda, nuUp, nuDown, 0.5, 1.0, 0.1);
        }

        public BatesDoubleExpDetJumpModel(final HestonProcess process, final double lambda, final double nuUp,
                final double nuDown, final double p) {
            this(process, lambda, nuUp, nuDown, p, 1.0, 0.1);
        }

        public BatesDoubleExpDetJumpModel(final HestonProcess process, final double lambda, final double nuUp,
                final double nuDown, final double p, final double kappaLambda) {
            this(process, lambda, nuUp, nuDown, p, kappaLambda, 0.1);
        }

        public BatesDoubleExpDetJumpModel(final HestonProcess process) {
            this(process, 0.1, 0.1, 0.1, 0.5, 1.0, 0.1);
        }

        public double kappaLambda() {
            return arguments_.get(9).get(0.0);
        }

        public double thetaLambda() {
            return arguments_.get(10).get(0.0);
        }
    }

}
