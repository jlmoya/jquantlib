/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */

package org.jquantlib.termstructures.inflation;

import org.jquantlib.termstructures.GlobalGuess;
import org.jquantlib.termstructures.InflationTermStructure;
import org.jquantlib.time.Date;

/** What the bootstrap has to know about the data of an inflation curve; the two kinds of curve only differ a little. */
interface InflationBootstrapTraits< TS extends InflationTermStructure > {

    /** First date of the curve. */
    Date initialDate(TS curve);

    /** Value at the first date. */
    double initialValue(TS curve);

    double guess(int i, double[] data, boolean validData);

    /** Where the global bootstrap starts. */
    GlobalGuess globalGuess(double[] data, double[] times, boolean validData);

    double minValueAfter(int i, double[] data, boolean validData);

    double maxValueAfter(int i, double[] data, boolean validData);

    /** Puts a guess into the data. */
    void updateGuess(double[] data, double level, int i);

    /** Upper bound for the convergence loop. */
    int maxIterations();
}
