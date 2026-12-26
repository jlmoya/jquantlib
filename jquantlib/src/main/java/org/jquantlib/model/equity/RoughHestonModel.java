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

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2026 Colin Alberts

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.model.equity;

import org.jquantlib.math.optimization.BoundaryConstraint;
import org.jquantlib.math.optimization.PositiveConstraint;
import org.jquantlib.model.CalibratedModel;
import org.jquantlib.model.ConstantParameter;
import org.jquantlib.processes.HestonProcess;

/**
 * Rough Heston model for the stochastic volatility of an asset.
 *
 * <p>The parameters are {@code theta}, {@code kappa}, {@code sigma}, {@code rho}, {@code v0} and the Hurst exponent, in this
 * order.
 *
 * <p>References: O. El Euch and M. Rosenbaum, The characteristic function of rough Heston models, Mathematical Finance 29(1),
 * 3-38 (2019); J. Gatheral, T. Jaisson and M. Rosenbaum, Volatility is rough, Quantitative Finance 18(6), 933-949 (2018).
 *
 * <p>Port of {@code QuantLib::RoughHestonModel} (v1.44.1 ql/models/equity/roughhestonmodel.{hpp,cpp}).
 */
public class RoughHestonModel extends CalibratedModel {

    private HestonProcess process_;

    /**
     * @param hurst Hurst exponent of the variance, in [0, 0.5]; with 0.5 the model is that of Heston
     */
    public RoughHestonModel(final HestonProcess process, final double hurst) {
        super(6);
        this.process_ = process;
        arguments_.set(0, new ConstantParameter(process.theta(), new PositiveConstraint()));
        arguments_.set(1, new ConstantParameter(process.kappa(), new PositiveConstraint()));
        arguments_.set(2, new ConstantParameter(process.sigma(), new PositiveConstraint()));
        arguments_.set(3, new ConstantParameter(process.rho(), new BoundaryConstraint(-1.0, 1.0)));
        arguments_.set(4, new ConstantParameter(process.v0(), new PositiveConstraint()));
        arguments_.set(5, new ConstantParameter(hurst, new BoundaryConstraint(0.0, 0.5)));

        process.riskFreeRate().addObserver(this);
        process.dividendYield().addObserver(this);
        process.s0().addObserver(this);
    }

    /** Level of the mean reversion of the variance. */
    public double theta() {
        return arguments_.get(0).get(0.0);
    }

    /** Speed of the mean reversion of the variance. */
    public double kappa() {
        return arguments_.get(1).get(0.0);
    }

    /** Volatility of the volatility. */
    public double sigma() {
        return arguments_.get(2).get(0.0);
    }

    /** Correlation of the asset and its variance. */
    public double rho() {
        return arguments_.get(3).get(0.0);
    }

    /** Variance at the start. */
    public double v0() {
        return arguments_.get(4).get(0.0);
    }

    /** Hurst exponent of the variance. */
    public double hurst() {
        return arguments_.get(5).get(0.0);
    }

    /** The Heston process with the current parameters, without the Hurst exponent. */
    public HestonProcess process() {
        return process_;
    }

    @Override
    protected void generateArguments() {
        process_ = new HestonProcess(process_.riskFreeRate(), process_.dividendYield(), process_.s0(), v0(), kappa(), theta(),
                sigma(), rho());
    }
}
