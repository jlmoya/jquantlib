/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/**
 * What {@link MakeVanillaSwap} and {@link VanillaSwap} do without a payment convention and without a fixed rate, against
 * C++. Reference: {@code migration-harness/cpp/probes/instruments/make_vanilla_swap_defaults_probe.cpp}.
 */
public class MakeVanillaSwapDefaultsTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("instruments/make_vanilla_swap_defaults");

    private static JSONObject expected(final String name) {
        return (JSONObject) REFERENCE.getCase(name).expectedRaw();
    }

    private static String payments(final VanillaSwap swap) {
        final StringBuilder sb = new StringBuilder(
                swap.paymentConvention() == BusinessDayConvention.ModifiedFollowing
                        ? "Modified Following"
                        : swap.paymentConvention().name());
        for (final CashFlow cf : swap.fixedLeg()) {
            sb.append(' ').append(cf.date().serialNumber());
        }
        for (final CashFlow cf : swap.floatingLeg()) {
            sb.append(' ').append(cf.date().serialNumber());
        }
        return sb.toString();
    }

    @Test
    public void paymentsFollowTheFloatingScheduleByDefault() {
        for (final int years : new int[] { 2, 30 }) {
            final String name = "payments/" + years + "Y";
            final JSONArray days = REFERENCE.getCase(name).inputs().getJSONArray("evaluation_days");
            for (int i = 0; i < days.length(); i++) {
                final Date today = new Date(days.getLong(i));
                new Settings().setEvaluationDate(today);
                final IborIndex index = new Euribor6M();
                final VanillaSwap made = new MakeVanillaSwap(new Period(years, TimeUnit.Years), index, 0.03)
                        .withFixedLegConvention(BusinessDayConvention.Unadjusted)
                        .withFixedLegTerminationDateConvention(BusinessDayConvention.Unadjusted)
                        .value();
                final VanillaSwap direct = new VanillaSwap(VanillaSwap.Type.Payer, 100.0, made.fixedSchedule(), 0.03,
                        new Thirty360(Thirty360.Convention.BondBasis), made.floatingSchedule(), index, 0.0,
                        index.dayCounter());
                assertEquals("MakeVanillaSwap, " + today, expected(name).getJSONArray("make").getString(i),
                        payments(made));
                assertEquals("constructor, " + today, expected(name).getJSONArray("constructor").getString(i),
                        payments(direct));
                // otherwise the next date change would notify every swap made so far
                new Settings().evaluationDate().deleteObservers();
            }
        }
    }

    @Test
    public void atTheMoneyRateUsesTheDiscountCurve() {
        final Date today = new Date(24, Month.December, 2026);
        new Settings().setEvaluationDate(today);
        final Date[] dates = { today, today.add(new Period(5, TimeUnit.Years)),
                today.add(new Period(40, TimeUnit.Years)) };
        final IborIndex index = new Euribor6M(new Handle<YieldTermStructure>(new InterpolatedZeroCurve<Linear>(
                Linear.class, dates, new double[] { 0.01, 0.03, 0.05 }, new Actual365Fixed())));
        final Handle<YieldTermStructure> discount =
                new Handle<YieldTermStructure>(new FlatForward(today, 0.08, new Actual365Fixed()));
        for (final int years : new int[] { 2, 10, 30 }) {
            final Period tenor = new Period(years, TimeUnit.Years);
            final JSONObject cpp = expected("atm/" + years + "Y");
            final double single = new MakeVanillaSwap(tenor, index).value().fixedRate();
            assertTrue("single curve, " + years + "Y: " + single,
                    Tolerance.tight(single, cpp.getDouble("single_curve")));
            final VanillaSwap dual = new MakeVanillaSwap(tenor, index).withDiscountingTermStructure(discount).value();
            assertTrue("discount curve, " + years + "Y: expected " + cpp.getDouble("discount_curve") + ", got "
                    + dual.fixedRate(), Tolerance.tight(dual.fixedRate(), cpp.getDouble("discount_curve")));
            assertEquals("a swap at the money is worth nothing", 0.0, dual.NPV(), 1.0e-14);
        }
    }
}
