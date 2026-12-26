package org.jquantlib.testsuite.termstructures.inflation;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.inflation.YearOnYearInflationSwapHelper;
import org.jquantlib.util.Observer;

/** End the test's subscriptions before restoring a date that may be past the helpers' maturities. */
public final class YoYHelperFixture implements AutoCloseable {

    private final List<YearOnYearInflationSwapHelper> helpers = new ArrayList<>();
    private final List<Handle<YieldTermStructure>> surfaceCurves = new ArrayList<>();

    /** Each surface creates its own swap helpers on the fixture's private nominal curve. */
    public void trackSurfaceCurve(final Handle<YieldTermStructure> nominal) {
        surfaceCurves.add(nominal);
    }

    public YearOnYearInflationSwapHelper track(final YearOnYearInflationSwapHelper helper) {
        helpers.add(helper);
        return helper;
    }

    @Override
    public void close() {
        // Like Observer::~Observer (v1.44.1 observable.hpp:232-235), detach from the
        // index and quotes as well as the evaluation date.
        for (final var curve : surfaceCurves) {
            for (final Observer observer : curve.getObservers()) {
                if (observer instanceof final YearOnYearInflationSwapHelper helper) {
                    helper.unregisterWithAll();
                }
            }
        }
        surfaceCurves.clear();
        helpers.forEach(YearOnYearInflationSwapHelper::unregisterWithAll);
        helpers.clear();
    }
}
