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

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.pricingengines.vanilla;

import org.jquantlib.math.Complex;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.model.equity.BatesDoubleExpModel.BatesDoubleExpDetJumpModel;

/**
 * BatesDoubleExpEngine variant with deterministic jump intensity.
 *
 * <p>Phase 5h.5-Bates port of QuantLib v1.42.1
 * {@code ql/pricingengines/vanilla/batesengine.{hpp,cpp}} {@code BatesDoubleExpDetJumpEngine}.
 */
public class BatesDoubleExpDetJumpEngine extends BatesDoubleExpEngine {

    private final BatesDoubleExpDetJumpModel detJumpModel_;

    /** Gauss-Laguerre integration of order 144. */
    public BatesDoubleExpDetJumpEngine(final BatesDoubleExpDetJumpModel model) {
        this(model, 144);
    }

    public BatesDoubleExpDetJumpEngine(final BatesDoubleExpDetJumpModel model, final int integrationOrder) {
        super(model, integrationOrder);
        this.detJumpModel_ = model;
    }

    /** Adaptive Gauss-Lobatto integration. */
    public BatesDoubleExpDetJumpEngine(final BatesDoubleExpDetJumpModel model, final double relTolerance, final int maxEvaluations) {
        super(model, relTolerance, maxEvaluations);
        this.detJumpModel_ = model;
    }

    @Override
    protected Complex addOnTerm(final double phi, final double t, final int j) {
        final Complex l = super.addOnTerm(phi, t, j);

        final double lambda = detJumpModel_.lambda();
        final double kappaLambda = detJumpModel_.kappaLambda();
        final double thetaLambda = detJumpModel_.thetaLambda();

        final double expNegKLt = JQuantMath.exp(-kappaLambda * t);
        final double scaleA = (kappaLambda * t - 1.0 + expNegKLt) * thetaLambda / (kappaLambda * t * lambda);
        final double scaleB = (1.0 - expNegKLt) / (kappaLambda * t);

        return l.mul(scaleA).add(l.mul(scaleB));
    }
}
