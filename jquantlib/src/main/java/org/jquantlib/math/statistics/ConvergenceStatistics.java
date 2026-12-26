/*
 Copyright (C) 2009 Ueli Hofstetter
 Copyright (C) 2010 Richard Gomes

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
 Copyright (C) 2005 Gary Kennedy
 Copyright (C) 2006 StatPro Italia srl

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

package org.jquantlib.math.statistics;

import org.jquantlib.QL;
import org.jquantlib.lang.annotation.QualityAssurance;
import org.jquantlib.lang.annotation.QualityAssurance.Quality;
import org.jquantlib.lang.annotation.QualityAssurance.Version;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.util.Pair;

import java.util.ArrayList;
import java.util.List;

/**
 * Statistics class with convergence table
 * <p>
 * This class decorates another statistics class adding a convergence table calculation. The table tracks the
 * convergence of the mean.
 * <p>
 * It is possible to specify the number of samples at which the mean should be stored by mean of the second template
 * parameter; the default is to store \f$ 2^{n-1} \f$ samples at the \f$ n \f$-th step.
 * <p>
 * C++ v1.44.1 derives from its first template parameter; here the decorated tool is a constructor argument, and
 * {@link #statistics()} gives it back. The sampling rule is a {@link DoublingConvergenceSteps} or a class derived from
 * it.
 *
 * @author Ueli Hofstetter
 * @author Richard Gomes
 */
@QualityAssurance( quality = Quality.Q4_UNIT, reviewers = { "Richard Gomes" }, version = Version.V097 )
public class ConvergenceStatistics {

    private static final String INCOMPATIBLE_ARRAY_SIZES = "incompatible array sizes";

    private final GenericRiskStatistics statistics;
    private final DoublingConvergenceSteps samplingRule;
    private final List< Pair< Integer, Double > > table;
    private int nextSampleSize;

    public ConvergenceStatistics() {
        this(new DoublingConvergenceSteps());
    }

    public ConvergenceStatistics(final DoublingConvergenceSteps rule) {
        this(new Statistics(), rule);
    }

    public ConvergenceStatistics(final GenericRiskStatistics statistics) {
        this(statistics, new DoublingConvergenceSteps());
    }

    /** QuantLib v1.44.1 convergencestatistics.hpp:90-99 copies both arguments before resetting the accumulator. */
    public ConvergenceStatistics(final GenericRiskStatistics statistics, final DoublingConvergenceSteps rule) {
        this.statistics = statistics.copyForConvergence();
        this.samplingRule = rule.copyForConvergence();
        this.table = new ArrayList<>();
        reset();
    }

    /** The decorated tool, with all samples added so far. */
    public GenericRiskStatistics statistics() {
        return statistics;
    }

    public void add(final double value) {
        add(value, 1.0);
    }

    public void add(final double value, final double weight) {
        this.statistics.add(value, weight);
        if ( this.statistics.samples() == nextSampleSize ) {
            table.add(new Pair< Integer, Double >(statistics.samples(), statistics.mean()));
            nextSampleSize = samplingRule.nextSamples(nextSampleSize);
        }
    }

    /**
     * adds a sequence of data to the set, with default weight
     */
    public void addSequence(final double[] datum) {
        for ( int i = 0; i < datum.length; i++ ) {
            add(datum[i]);
        }
    }

    /**
     * adds a sequence of data to the set, each with its weight
     */
    public void addSequence(final double[] datum, final double[] weights) {
        QL.require(datum.length == weights.length, INCOMPATIBLE_ARRAY_SIZES);
        for ( int i = 0; i < datum.length; i++ ) {
            add(datum[i], weights[i]);
        }
    }

    /**
     * adds a sequence of data to the set, with default weight
     */
    public void addSequence(final Array datum) {
        for ( int i = 0; i < datum.size(); i++ ) {
            add(datum.get(i));
        }
    }

    /**
     * adds a sequence of data to the set, each with its weight
     */
    public void addSequence(final Array datum, final Array weights) {
        QL.require(datum.size() == weights.size(), INCOMPATIBLE_ARRAY_SIZES);
        for ( int i = 0; i < datum.size(); i++ ) {
            add(datum.get(i), weights.get(i));
        }
    }

    public void reset() {
        statistics.reset();
        nextSampleSize = samplingRule.initialSamples();
        table.clear();
    }

    public List< Pair< Integer, Double > > convergenceTable() {
        return table;
    }

}
