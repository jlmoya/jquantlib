/*
 Copyright (C) 2009 Richard Gomes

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

package org.jquantlib.pricingengines;

import org.jquantlib.instruments.Instrument;
import org.jquantlib.model.CalibratedModel;
import org.jquantlib.quotes.Handle;

/**
 * Base class for some pricing engine on a particular model.
 * <p>
 * Derived engines only need to implement the {@code calculate()} method.
 *
 * @author Richard Gomes
 */
public abstract class GenericModelEngine< M extends CalibratedModel, A extends Instrument.Arguments, R extends Instrument.Results >
        extends GenericEngine< A, R > {

    //
    // protected fields
    //

    protected final Handle< M > model_;

    //
    // public constructors
    //

    public GenericModelEngine(final A arguments, final R results) {
        this(new Handle< M >(), arguments, results);
    }

    public GenericModelEngine(final Handle< M > model, final A arguments, final R results) {
        super(arguments, results);
        this.model_ = model;
        this.model_.addObserver(this);
    }

    public GenericModelEngine(final M model, final A arguments, final R results) {
        this(new Handle< M >(model), arguments, results);
    }

    //
    // protected methods
    //

    /** The model of the handle; an exception if there is none. */
    protected final M model() /* @ReadOnly */ {
        return model_.currentLink();
    }

}
