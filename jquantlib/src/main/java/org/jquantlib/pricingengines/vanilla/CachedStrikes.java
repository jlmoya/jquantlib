/*
 Copyright (C) 2008 Andreas Gaida
 Copyright (C) 2008, 2009 Ralph Schreyer
 Copyright (C) 2008, 2009, 2015 Klaus Spanderen
 Copyright (C) 2015 Johannes Göttker-Schnetmann

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */
package org.jquantlib.pricingengines.vanilla;

import java.util.ArrayList;
import java.util.List;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.instruments.OneAssetOption;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.PlainVanillaPayoff;

/** Results for several strikes from one finite-difference solution. */
final class CachedStrikes {

    private record Entry(Exercise exercise, Option.Type type, double strike, double[] results) { }

    private final List< Entry > entries = new ArrayList<>();

    void clear() {
        entries.clear();
    }

    void add(final Exercise exercise, final Option.Type type, final double strike, final double value,
            final double delta, final double gamma, final double theta) {
        entries.add(new Entry(exercise, type, strike, new double[] { value, delta, gamma, theta }));
    }

    /** Adds to the value of the entry at the given position. */
    void correct(final int i, final double correction) {
        entries.get(i).results[0] += correction;
    }

    /** Copies the results for these arguments if they are known. */
    boolean copyTo(final OneAssetOption.ArgumentsImpl arguments, final OneAssetOption.ResultsImpl results) {
        if ( !(arguments.payoff instanceof final PlainVanillaPayoff payoff) ) {
            return false;
        }
        for ( final Entry e : entries ) {
            if ( e.exercise.type() == arguments.exercise.type() && e.exercise.dates().equals(arguments.exercise.dates())
                    && e.strike == payoff.strike() && e.type == payoff.optionType() ) {
                results.value = e.results[0];
                results.greeks().delta = e.results[1];
                results.greeks().gamma = e.results[2];
                results.greeks().theta = e.results[3];
                return true;
            }
        }
        return false;
    }
}
