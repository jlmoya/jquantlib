/*
 Copyright (C) 2008 Roland Lichters
 Copyright (C) 2009, 2014 Jose Aparicio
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
package org.jquantlib.experimental.credit;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiFunction;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.experimental.math.CopulaPolicy;
import org.jquantlib.math.Beta;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.InverseCumulativeNormal;
import org.jquantlib.math.randomnumbers.SobolRsg;
import org.jquantlib.math.randomnumbers.UniformRandomSequenceGenerator;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.statistics.GeneralStatistics;
import org.jquantlib.math.statistics.Histogram;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.time.Date;

/**
 * Loss model of a basket by Monte Carlo simulation of a latent model. It keeps the defaults of each path and takes all
 * statistics from them. Derived classes know the latent model and what a default loses.
 *
 * <p>Port of {@code RandomLM} in {@code ql/experimental/credit/randomdefaultlatentmodel.hpp}. The generator, a template
 * argument in C++, is a function of dimension and seed here; it is {@link SobolRsg} if none is given.
 *
 * @param <P> the copula of the latent model
 */
public abstract class RandomLM< P extends CopulaPolicy > extends DefaultLossModel {

    /** Longest time to a default in days. */
    public static final int MAX_HORIZON_DAYS = 4050; // over 11 years

    protected static final double DEFAULT_ACCURACY = 1.0e-6;
    protected static final long DEFAULT_SEED = 2863311530L;

    private final LatentModel< P > latentModel_;
    private final P copula_;
    private final int nSims_;
    private final double accuracy_;
    private final long seed_;
    private final BiFunction< Integer, Long, UniformRandomSequenceGenerator > generator_;

    /** Defaults of each path. */
    private final ArrayList< List< DefaultSimEvent > > simsBuffer_ = new ArrayList<>();
    /** Probability of each name to default before the horizon. */
    private double[] horizonDefaultPs_;
    private int horizonCutoffCount_;
    private boolean calculated_;

    protected RandomLM(final LatentModel< P > latentModel, final int nSims, final double accuracy, final long seed,
            final BiFunction< Integer, Long, UniformRandomSequenceGenerator > generator) {
        this.latentModel_ = latentModel;
        this.copula_ = latentModel.copula();
        this.nSims_ = nSims;
        this.accuracy_ = accuracy;
        this.seed_ = seed;
        this.generator_ = generator;
        new Settings().evaluationDate().addObserver(this);
    }

    protected static UniformRandomSequenceGenerator sobol(final int dimension, final long seed) {
        return new SobolRsg(dimension, seed);
    }

    /** The default of a name on a day, with all that a path has to keep of it. */
    protected abstract DefaultSimEvent event(double[] sample, int iName, int dayFromRef,
            DefaultProbabilityTermStructure curve);

    /** Part of the exposure that is recovered in a default. */
    public abstract double getEventRecovery(DefaultSimEvent event);

    public int nSims() {
        return nSims_;
    }

    /** Defaults of a path. */
    public List< DefaultSimEvent > getSim(final int iSim) {
        calculate();
        return Collections.unmodifiableList(simsBuffer_.get(iSim));
    }

    @Override
    public void update() {
        simsBuffer_.clear();
        calculated_ = false;
        if ( basket != null ) {
            basket.notifyObservers();
        }
        super.update();
    }

    /** To be called at the end of {@link #resetModel()}: the baskets that share this model have to set it again. */
    protected void basketChanged() {
        calculated_ = false;
        notifyObservers();
    }

    // QuantLib v1.44.1 randomdefaultlatentmodel.hpp:108-130,893-906. Reassignment appends
    // another block. Only update() clears the paths, and statistics read the first nSims_.
    private void calculate() {
        if ( !calculated_ ) {
            initDates();
            performSimulations();
            calculated_ = true;
        }
    }

    private void initDates() {
        final Date maxHorizonDate = new Settings().evaluationDate().add(MAX_HORIZON_DAYS);
        if ( horizonDefaultPs_ == null ) {
            horizonDefaultPs_ = new double[basket.size()];
        }
        // QuantLib v1.44.1 randomdefaultlatentmodel.hpp:863-875 and randomlosslatentmodel.hpp:107-120
        // append each successful query, even before a failure. Only the first basket.size() entries
        // are read, but subsequent queries can still throw.
        for ( int iName = 0; iName < horizonDefaultPs_.length; ++iName ) {
            final double probability = curve(iName).currentLink().defaultProbability(maxHorizonDate, true);
            if ( horizonCutoffCount_ < horizonDefaultPs_.length ) {
                horizonDefaultPs_[horizonCutoffCount_++] = probability;
            }
        }
    }

    private void performSimulations() {
        final FactorSampler< P > sampler = new FactorSampler<>(generator_.apply(copula_.numFactors(), seed_), copula_);
        simsBuffer_.ensureCapacity(simsBuffer_.size() + nSims_);
        for ( int i = 0; i < nSims_; ++i ) {
            nextSample(sampler.nextSequence().value());
        }
    }

    private void nextSample(final double[] sample) {
        final List< DefaultSimEvent > events = new ArrayList<>();
        // QuantLib v1.44.1 randomdefaultlatentmodel.hpp:925 and randomlosslatentmodel.hpp:161
        // retain even a partially filled path if inversion throws.
        simsBuffer_.add(events);
        for ( int iName = 0; iName < horizonDefaultPs_.length; ++iName ) {
            final double latentVarSample = latentModel_.latentVarValue(sample, iName);
            final double simDefaultProb = latentModel_.cumulativeY(latentVarSample, iName);
            if ( horizonDefaultPs_[iName] >= simDefaultProb ) {
                final DefaultProbabilityTermStructure curve = curve(iName).currentLink();
                final Date curveRef = curve.referenceDate();
                final Ops.DoubleOp root = t -> {
                    QL.require(t >= 0.0, "t < 0");
                    return curve.defaultProbability(curveRef.add((int) t), true) - simDefaultProb;
                };
                final int day = (int) new Brent().solve(root, accuracy_, 0.0, 1.0);
                events.add(event(sample, iName, day, curve));
            }
        }
    }

    private Handle< DefaultProbabilityTermStructure > curve(final int iName) {
        final Pool pool = basket.pool();
        return pool.get(pool.names().get(iName)).defaultProbability(basket.defaultKeys().get(iName));
    }

    //
    // statistics
    //

    private static int daysFromToday(final Date d) {
        return (int) (d.serialNumber() - new Settings().evaluationDate().serialNumber());
    }

    private static int daysInFuture(final Date d) {
        final int days = daysFromToday(d);
        QL.require(days > 0, "Date for statistic must be in the future.");
        return days;
    }

    private double lossOf(final DefaultSimEvent event) {
        final Date eventDate = new Settings().evaluationDate().add(event.dayFromRef);
        return basket.exposure(basket.names().get(event.nameIdx), eventDate) * (1.0 - getEventRecovery(event));
    }

    private double tranched(final double portfolioLoss) {
        final double attachAmount = basket.attachmentAmount();
        return Math.min(Math.max(portfolioLoss - attachAmount, 0.0), basket.detachmentAmount() - attachAmount);
    }

    /** Loss of the tranche up to a day in each path. */
    private double[] trancheLosses(final int days) {
        calculate();
        final double[] losses = new double[nSims_];
        for ( int iSim = 0; iSim < nSims_; ++iSim ) {
            double portfolioLoss = 0.0;
            for ( final DefaultSimEvent event : simsBuffer_.get(iSim) ) {
                if ( days > event.dayFromRef ) {
                    portfolioLoss += lossOf(event);
                }
            }
            losses[iSim] = tranched(portfolioLoss);
        }
        return losses;
    }

    @Override
    public double probAtLeastNEvents(final int n, final Date d) {
        calculate();
        final int days = daysInFuture(d);
        if ( n == 0 ) {
            return 1.0;
        }
        double counts = 0.0;
        for ( int iSim = 0; iSim < nSims_; ++iSim ) {
            final List< DefaultSimEvent > events = simsBuffer_.get(iSim);
            if ( events.stream().filter(event -> days > event.dayFromRef).count() >= n ) {
                counts++;
            }
        }
        return counts / nSims_;
    }

    /** The order of the results is that of the simulated pool. */
    @Override
    public List< Double > probsBeingNthEvent(final int n, final Date d) {
        calculate();
        QL.require(n > 0 && n <= basket.size(), "Impossible number of defaults.");
        final int days = daysInFuture(d);
        final double[] hits = new double[basket.size()];
        for ( int iSim = 0; iSim < nSims_; ++iSim ) {
            final List< DefaultSimEvent > events = simsBuffer_.get(iSim);
            // as in C++ only the first of several defaults on one day counts
            final TreeMap< Integer, Integer > namesDefaulting = new TreeMap<>();
            for ( final DefaultSimEvent event : events ) {
                if ( days > event.dayFromRef ) {
                    namesDefaulting.putIfAbsent(event.dayFromRef, event.nameIdx);
                }
            }
            if ( namesDefaulting.size() >= n ) {
                hits[namesDefaulting.values().stream().skip(n - 1).findFirst().orElseThrow()]++;
            }
        }
        final List< Double > result = new ArrayList<>(hits.length);
        for ( final double hit : hits ) {
            result.add(hit / nSims_);
        }
        return result;
    }

    @Override
    public double defaultCorrelation(final Date d, final int iName, final int jName) {
        calculate();
        final int days = daysInFuture(d);
        double expectedDefiDefj = 0.0;
        double expectedDefi = 0.0;
        double expectedDefj = 0.0;
        for ( int iSim = 0; iSim < nSims_; ++iSim ) {
            final List< DefaultSimEvent > events = simsBuffer_.get(iSim);
            double imatch = 0.0;
            double jmatch = 0.0;
            for ( final DefaultSimEvent event : events ) {
                if ( days > event.dayFromRef ) {
                    if ( event.nameIdx == iName ) {
                        imatch = 1.0;
                    }
                    if ( event.nameIdx == jName ) {
                        jmatch = 1.0;
                    }
                }
            }
            expectedDefiDefj += imatch * jmatch;
            expectedDefi += imatch;
            expectedDefj += jmatch;
        }
        expectedDefiDefj /= nSims_ - 1; // unbiased
        expectedDefi /= nSims_;
        expectedDefj /= nSims_;
        return (expectedDefiDefj - expectedDefi * expectedDefj) / Math.sqrt(
                expectedDefi * expectedDefj * (1.0 - expectedDefi) * (1.0 - expectedDefj));
    }

    @Override
    public double expectedTrancheLoss(final Date d) {
        return expectedTrancheLossInterval(d, 0.95)[0];
    }

    /** Expected loss of the tranche and half the width of its confidence interval. */
    public double[] expectedTrancheLossInterval(final Date d, final double confidencePerc) {
        final GeneralStatistics lossStats = new GeneralStatistics();
        for ( final double loss : trancheLosses(daysFromToday(d)) ) {
            lossStats.add(loss);
        }
        return new double[] { lossStats.mean(),
                lossStats.errorEstimate() * new InverseCumulativeNormal().op(0.5 * (1.0 + confidencePerc)) };
    }

    @Override
    public Map< Double, Double > lossDistribution(final Date d) {
        final Histogram hist = computeHistogram(d);
        final double[] breaks = hist.breaks();
        final Map< Double, Double > distrib = new TreeMap<>();
        double sum = hist.frequency(0);
        distrib.put(0.0, sum);
        for ( int i = 1; i < hist.bins(); ++i ) {
            sum += hist.frequency(i);
            // equal breaks keep their first value, as in a std::map
            distrib.putIfAbsent(breaks[i - 1], sum);
        }
        return distrib;
    }

    public Histogram computeHistogram(final Date d) {
        final double[] losses = trancheLosses(daysNotInPast(d));
        // avoid using as many points as in the simulation
        return new Histogram(losses, Math.min(losses.length, 150));
    }

    private static int daysNotInPast(final Date d) {
        final int days = daysFromToday(d);
        QL.require(days >= 0, "Requested percentile date must lie after computation date.");
        return days;
    }

    /**
     * Expected shortfall with a correction for distributions with jumps: McNeil, Frey and Embrechts, "Quantitative Risk
     * Management", equation 2.25.
     */
    @Override
    public double expectedShortfall(final Date d, final double percent) {
        final int days = daysNotInPast(d);
        if ( days == 0 ) {
            return 0.0;
        }
        final double[] losses = trancheLosses(days);
        Arrays.sort(losses);
        final int position = index(Math.ceil(percent * nSims_));
        final double perctlInf = losses[position];
        // probability of values not below the quantile
        final double probOverQ = (double) (nSims_ - position) / nSims_;
        double tail = 0.0;
        for ( int i = position; i < nSims_; ++i ) {
            tail += losses[i];
        }
        return (perctlInf * (1.0 - percent - probOverQ) + tail / nSims_) / (1.0 - percent);
    }

    /** C++ reads outside its vector where this takes the first or the last path. */
    private int index(final double position) {
        return (int) Math.min(Math.max(position, 0.0), nSims_ - 1.0);
    }

    @Override
    public double percentile(final Date d, final double percent) {
        return percentileAndInterval(d, percent)[0];
    }

    /**
     * The quantile and the lower and upper end of its 95% confidence interval; appendix A of M. Pritsker, "Evaluating
     * value-at-risk methodologies: accuracy versus computational time", 1996.
     */
    public double[] percentileAndInterval(final Date d, final double percent) {
        QL.require(percent >= 0.0 && percent <= 1.0, "Incorrect percentile");
        final double[] rankLosses = trancheLosses(daysFromToday(d));
        Arrays.sort(rankLosses);
        final int quantilePosition = index(Math.floor(nSims_ * percent));

        final double confInterval = 0.95;
        int r = quantilePosition - 1;
        int s = quantilePosition + 1;
        boolean rLocked = false;
        boolean sLocked = false;
        for ( int delta = 1; delta < quantilePosition; ++delta ) {
            final double cached = Beta.incompleteBetaFunction(s, nSims_ + 1 - s, percent, 1.0e-8, 500);
            final double pMinus = Beta.incompleteBetaFunction(r + 1, nSims_ - r, percent, 1.0e-8, 500) - cached;
            final double pPlus = Beta.incompleteBetaFunction(r, nSims_ - r + 1, percent, 1.0e-8, 500) - cached;
            rLocked |= pMinus > confInterval;
            sLocked |= pPlus >= confInterval;
            if ( rLocked && sLocked ) {
                break;
            }
            r--;
            s = Math.min(nSims_ - 1, s + 1);
        }
        return new double[] { rankLosses[quantilePosition], rankLosses[index(r)], rankLosses[index(s)] };
    }

    @Override
    public List< Double > splitVaRLevel(final Date d, final double loss) {
        final List< Double > varLevels = new ArrayList<>();
        for ( final double level : splitVaRAndError(d, loss, 0.95)[0] ) {
            varLevels.add(level * loss);
        }
        return varLevels;
    }

    /**
     * Distributes the losses of the paths above a level, in units of the total, along the names. The rows of the result
     * are the means, the lower and the upper ends of their confidence intervals.
     */
    public double[][] splitVaRAndError(final Date d, final double loss, final double confInterval) {
        final int days = daysFromToday(d);
        final double[] losses = trancheLosses(days);
        final int numLiveNames = basket.remainingSize();
        final GeneralStatistics[] splitStats = new GeneralStatistics[numLiveNames];
        Arrays.setAll(splitStats, i -> new GeneralStatistics());

        for ( int iSim = 0; iSim < nSims_; ++iSim ) {
            if ( !(losses[iSim] > loss) ) {
                continue;
            }
            final double[] split = new double[numLiveNames];
            double cumulated = 0.0;
            for ( final DefaultSimEvent event : simsBuffer_.get(iSim).stream()
                    .filter(e -> days > e.dayFromRef).sorted().toList() ) {
                final double before = tranched(cumulated);
                cumulated += lossOf(event);
                split[event.nameIdx] += tranched(cumulated) - before;
            }
            for ( int iName = 0; iName < numLiveNames; ++iName ) {
                splitStats[iName].add(split[iName] / tranched(cumulated));
            }
        }

        final double[][] result = new double[3][numLiveNames];
        final double confidFactor = new InverseCumulativeNormal().op(0.5 + confInterval / 2.0);
        for ( int iName = 0; iName < numLiveNames; ++iName ) {
            final double mean = splitStats[iName].mean();
            final double error = confidFactor * splitStats[iName].errorEstimate();
            result[0][iName] = mean;
            result[1][iName] = mean - error;
            result[2][iName] = mean + error;
        }
        return result;
    }
}
