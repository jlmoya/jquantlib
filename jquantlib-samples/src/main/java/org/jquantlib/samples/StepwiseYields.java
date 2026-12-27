package org.jquantlib.samples;

import java.util.Locale;

import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.SimpleCashFlow;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;

/** Reprice a short first coupon and a final payment under two composite yields. */
public final class StepwiseYields implements Runnable {
    public record Risk(double price, double duration, double convexity) {}

    public static Risk compute(final Compounding rule) {
        final Date settlement = new Date(15, Month.January, 2026);
        final Leg leg = new Leg();
        leg.add(new SimpleCashFlow(1.25, new Date(15, Month.April, 2026)));
        leg.add(new SimpleCashFlow(105.00, new Date(15, Month.April, 2027)));
        // CashFlows knows each interval's position. A single discount factor cannot tell which is last.
        final var rate = new InterestRate(0.045, new Actual365Fixed(), rule, Frequency.Semiannual);
        return new Risk(CashFlows.npv(leg, rate, false, settlement, settlement),
                CashFlows.duration(leg, rate, CashFlows.Duration.Modified, false, settlement, settlement),
                CashFlows.convexity(leg, rate, false, settlement, settlement));
    }

    private static void print(final String interval, final Risk risk) {
        System.out.printf(Locale.ROOT, "%-22s %12.6f %20.6f %12.6f%n",
                interval, risk.price(), risk.duration(), risk.convexity());
    }

    @Override
    public void run() {
        System.out.println("Yield 4.50%, Actual/365 Fixed. Pay 1.25 in three months and 105 a year later.");
        System.out.println("Simple interest on       PV per 100    Modified duration    Convexity");
        print("First interval", compute(Compounding.SimpleThenCompounded));
        print("Final interval", compute(Compounding.CompoundedThenSimple));
    }

    public static void main(final String[] args) {
        new StepwiseYields().run();
    }
}
