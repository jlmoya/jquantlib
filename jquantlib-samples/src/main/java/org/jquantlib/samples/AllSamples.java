package org.jquantlib.samples;

import java.util.List;
import java.util.function.Supplier;

public class AllSamples {

    public static void main(final String args[]) {
        new AllSamples().runCompleteSamples();
    }

    private static final List<Supplier<Runnable>> COMPLETE = List.of(
        AsianOptions::new,
        // a small tree, so that this takes seconds and not minutes
        () -> new BermudanSwaption(50),
        Bonds::new,
        CVAIRS::new,
        Calendars::new,
        CallableBonds::new,
        ConvertibleBonds::new,
        CoxRossWithHullWhite::new,
        Dates::new,
        DiscreteHedging::new,
        EquityOptions::new,
        FRA::new,
        LatentModels::new,
        MultidimIntegrals::new,
        Processes::new,
        Replication::new,
        Repo::new,
        Swap::new,
        VolatilityTermStructures::new,
        YieldCurveTermStructures::new
    );

    /**
     * The inhomogeneous pool of BasketLosses gives 25.5888 and not 26.111, because the bucket limits of Distribution are
     * not summed up as in C++. SobolChartSample opens a window.
     */
    private static final List<Supplier<Runnable>> PENDING = List.of(
        BasketLosses::new,
        SobolChartSample::new
    );

    public void runCompleteSamples() {
        run(COMPLETE);
    }

    public void runPendingSamples() {
        run(PENDING);
    }

    private static void run(final List<Supplier<Runnable>> samples) {
        for (final Supplier<Runnable> supplier : samples) {
            final Runnable sample = supplier.get();
            System.err.println();
            System.err.println("*************************************************************");
            System.err.println("* Running " + sample.getClass().getSimpleName());
            System.err.println("*************************************************************");
            sample.run();
        }
    }

}
