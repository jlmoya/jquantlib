package org.jquantlib.samples;

import static org.junit.Assert.assertEquals;

import org.jquantlib.Settings;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.junit.Test;

/** Results from C++ QuantLib 1.44.1 on identical inputs. */
public class TestReleaseExamples {
    @Test
    public void jointSettlement() {
        assertEquals(new JointSettlement.Dates(new Date(12, Month.June, 2026),
                        new Date(15, Month.June, 2026), new Date(15, Month.June, 2026)),
                JointSettlement.compute(new Date(10, Month.June, 2026)));
        assertEquals(new JointSettlement.Dates(new Date(17, Month.September, 2026),
                        new Date(16, Month.September, 2026), new Date(17, Month.September, 2026)),
                JointSettlement.compute(new Date(14, Month.September, 2026)));
    }

    @Test
    public void stepwiseYields() {
        final var first = StepwiseYields.compute(Compounding.SimpleThenCompounded);
        assertEquals(100.56396892089494, first.price(), 1e-13);
        assertEquals(1.209841529362613, first.duration(), 1e-14);
        assertEquals(2.0071606787826597, first.convexity(), 1e-14);
        final var last = StepwiseYields.compute(Compounding.CompoundedThenSimple);
        assertEquals(100.61831422301634, last.price(), 1e-13);
        assertEquals(1.1863287974228931, last.duration(), 1e-14);
        assertEquals(2.4408892106749049, last.convexity(), 1e-14);
    }

    @Test
    public void stubCoupons() {
        // C++ stub_ibor_coupon_probe.cpp, coupons ending on serial date 42389.
        final Date before = new Settings().evaluationDate().clone();
        final var result = StubCoupons.compute();
        assertEquals(before, new Settings().evaluationDate());
        assertEquals(0.01977528920000799, result.closest().fixing(), 1e-14);
        assertEquals(0.6984334921113842, result.closest().amount(), 1e-14);
        assertEquals(0.018235387704059233, result.interpolated().fixing(), 1e-14);
        assertEquals(0.6458201909998016, result.interpolated().amount(), 1e-14);
    }
}
