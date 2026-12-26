package org.jquantlib.indexes.ibor;

import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;

/** @deprecated Former name of {@link Tonar}. */
@Deprecated(since = "1.40")
public class Tona extends Tonar {
    public Tona() {
        super();
    }

    public Tona(final Handle<YieldTermStructure> curve) {
        super(curve);
    }
}
