package org.jquantlib.samples;

import java.util.Arrays;

import org.jquantlib.lang.iterators.Iterables;

@SuppressWarnings("deprecation")
public class AllSamples {

    static public void main(final String args[]) {
        final AllSamples samples = new AllSamples();
        
        samples.runCompleteSamples();
        samples.runIncompleteSamples();
    }
    
    
    
    private static final Class<?> complete[] = {
        Bonds.class,
        Calendars.class, 
        ConvertibleBonds.class, 
        CoxRossWithHullWhite.class,
        Dates.class, 
        DiscreteHedging.class,
        FRA.class, 
        Processes.class,
        Repo.class,
        Swap.class,
        VolatilityTermStructures.class, 
        YieldCurveTermStructures.class,
    };

    private static final Class<?> incomplete[] = {
        EquityOptions.class, 
    };

    
    /** The first two stop before they price anything, the last one opens a window. */
    private static final Class<?> pending[] = {
        BermudanSwaption.class, 
        Replication.class, 
        SobolChartSample.class
    };
    

    public void runCompleteSamples() {
        testSamples(complete);
    }
    
    public void runIncompleteSamples() {
        testSamples(incomplete);
    }
    
    public void runPendingSamples() {
        testSamples(pending);
    }

    private void testSamples(final Class<?> klasses[]) {
        for (final Class<?> klass : Iterables.unmodifiableIterable(Arrays.asList(klasses).iterator())) {
            System.err.println();
            System.err.println("*************************************************************");
            System.err.println("* Running " + klass.getSimpleName());
            System.err.println("*************************************************************");
            Runnable r = null;
            try {
                r = (Runnable) klass.newInstance();
                r.run();
            } catch (final Exception e) {
                throw new RuntimeException(e);
            }
        }
    }

}
