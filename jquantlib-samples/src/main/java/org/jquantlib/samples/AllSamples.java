package org.jquantlib.samples;

import java.util.List;
import java.util.function.Supplier;

public class AllSamples {

    public static void main(final String args[]) {
        new AllSamples().runCompleteSamples();
    }

    private static final List<Supplier<Runnable>> COMPLETE = List.of(
        AsianOptions::new,
        BasketLosses::new,
        // a small tree, so that this takes seconds and not minutes
        () -> new BermudanSwaption(50),
        Bonds::new,
        CDS::new,
        CVAIRS::new,
        Calendars::new,
        CallableBonds::new,
        ConvertibleBonds::new,
        CoxRossWithHullWhite::new,
        Dates::new,
        DiscreteHedging::new,
        EquityOptions::new,
        FRA::new,
        FittedBondCurve::new,
        Gaussian1dModels::new,
        () -> new GlobalOptimizer(new int[] { 3, 10 }, 127),
        JointSettlement::new,
        LatentModels::new,
        () -> new MarketModels(new MarketModels.Paths(512, 512, 128, 8, 15)),
        MulticurveBootstrapping::new,
        MultidimIntegrals::new,
        Processes::new,
        Replication::new,
        Repo::new,
        StepwiseYields::new,
        StubCoupons::new,
        Swap::new,
        VolatilityTermStructures::new,
        YieldCurveTermStructures::new
    );

    /** SobolChartSample opens a window. */
    private static final List<Supplier<Runnable>> PENDING = List.of(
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
