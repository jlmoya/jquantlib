/*
 Copyright (C) 2012, 2013 Grzegorz Andruszkiewicz
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
*/

package org.jquantlib.experimental.catbonds;

import org.jquantlib.daycounters.ActualActual;
import org.jquantlib.experimental.math.StandardRandomEngine;
import org.jquantlib.time.Date;

import java.util.List;

/**
 * Simulation of catastrophes with exponential times between them and beta distributed losses.
 *
 * <p>Port of {@code BetaRiskSimulation} in {@code ql/experimental/catbonds/catrisk.cpp}. Every simulation draws the
 * same random numbers.
 */
public class BetaRiskSimulation extends CatSimulation {

    private final double maxLoss_;
    private final int dayCount_;
    private final double yearFraction_;
    private final double lambda_;
    private final double alpha_;
    private final double beta_;
    private final StandardRandomEngine rng_ = new StandardRandomEngine();

    public BetaRiskSimulation(final Date start, final Date end, final double maxLoss, final double lambda,
            final double alpha, final double beta) {
        super(start, end);
        this.maxLoss_ = maxLoss;
        this.lambda_ = lambda;
        this.alpha_ = alpha;
        this.beta_ = beta;

        final ActualActual dayCounter = new ActualActual(ActualActual.Convention.ISDA);
        this.dayCount_ = (int) dayCounter.dayCount(start, end);
        this.yearFraction_ = dayCounter.yearFraction(start, end);
    }

    /** A loss between zero and the maximum loss. */
    public double generateBeta() {
        final double x = rng_.gamma(alpha_);
        final double y = rng_.gamma(beta_);
        return x * maxLoss_ / (x + y);
    }

    @Override
    public boolean nextPath(final List< DateRealPair > path) {
        path.clear();
        double eventFraction = rng_.exponential(lambda_);
        while ( eventFraction <= yearFraction_ ) {
            final int days = (int) Math.round(eventFraction * dayCount_ / yearFraction_);
            final Date eventDate = start_.add(days);
            if ( !eventDate.le(end_) ) {
                break;
            }
            path.add(new DateRealPair(eventDate, generateBeta()));
            eventFraction = rng_.exponential(lambda_);
        }
        return true;
    }
}
