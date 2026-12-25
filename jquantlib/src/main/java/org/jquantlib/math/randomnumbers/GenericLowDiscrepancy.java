/*
 Copyright (C) 2007 Richard Gomes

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

/*
 Copyright (C) 2004 Ferdinando Ametrano
 Copyright (C) 2000, 2001, 2002, 2003 RiskMap srl
 Copyright (C) 2004 Walter Penschke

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

package org.jquantlib.math.randomnumbers;

import org.jquantlib.lang.exceptions.LibraryException;

/**
 * Traits for low-discrepancy sequence generation. C++ picks the types with template parameters, here the classes are
 * given to the constructor. Both need the constructors that C++ uses: one taking the dimension and the seed for
 * {@code URSG}, and one without arguments for {@code IC}.
 *
 * @param <URSG> represents the UniformRandomSequenceGenerator
 * @param <IC>   represents the InverseCumulative
 * @author Richard Gomes
 * @see LowDiscrepancy
 */
public class GenericLowDiscrepancy< URSG extends UniformRandomSequenceGenerator, IC extends InverseCumulative > {

    /** Whether the generated samples allow an error estimate. */
    public static final boolean ALLOWS_ERROR_ESTIMATE = false;

    /** The inverse cumulative function to use; if {@code null}, a default one is built for each generator. */
    public IC icInstance = null;

    private final Class< URSG > classURSG;
    private final Class< IC > classIC;

    public GenericLowDiscrepancy(final Class< URSG > classURSG, final Class< IC > classIC) {
        this.classURSG = classURSG;
        this.classIC = classIC;
    }

    public InverseCumulativeRsg< URSG, IC > makeSequenceGenerator(final /*@NonNegative*/ int dimension,
            final /*@NonNegative*/ long seed) {
        try {
            final URSG ursg = classURSG.getConstructor(int.class, long.class).newInstance(dimension, seed);
            final IC ic = icInstance != null ? icInstance : classIC.getConstructor().newInstance();
            return new InverseCumulativeRsg<>(ursg, ic);
        } catch ( final ReflectiveOperationException e ) {
            throw new LibraryException(e);
        }
    }

}
