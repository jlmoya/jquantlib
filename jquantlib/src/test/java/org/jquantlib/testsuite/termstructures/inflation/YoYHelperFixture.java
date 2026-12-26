package org.jquantlib.testsuite.termstructures.inflation;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.termstructures.inflation.YearOnYearInflationSwapHelper;

/** End the test's subscriptions before restoring a date that may be past the helpers' maturities. */
public final class YoYHelperFixture implements AutoCloseable {

    private final List<YearOnYearInflationSwapHelper> helpers = new ArrayList<>();

    public YearOnYearInflationSwapHelper track(final YearOnYearInflationSwapHelper helper) {
        helpers.add(helper);
        return helper;
    }

    @Override
    public void close() {
        // Like Observer::~Observer (v1.44.1 observable.hpp:232-235), detach from the
        // index and quotes as well as the evaluation date.
        helpers.forEach(YearOnYearInflationSwapHelper::unregisterWithAll);
        helpers.clear();
    }
}
