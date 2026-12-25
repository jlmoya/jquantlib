package org.jquantlib.testsuite.indexes;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.OvernightIndexedCoupon;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.currencies.America.USDCurrency;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.OvernightIndexedSwapIndex;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.OvernightIndexedSwap;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Averaging and telescopic value dates of an {@link OvernightIndexedSwapIndex} against C++. Its swap has them, its fixing
 * does not depend on them. Reference: {@code migration-harness/cpp/probes/python/indexes_oisaveraging.cpp}.
 */
public class OvernightIndexedSwapIndexReferenceTest {

    private static final Date TODAY = new Date(15, Month.June, 2026);

    private final Date savedDate = new Settings().evaluationDate().clone();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void matchesCpp() {
        final ReferenceReader reference = ReferenceReader.load("python/indexes_oisaveraging");
        final ReferenceCheck check = new ReferenceCheck();
        check.date("fixing date", reference.getCase("fixing_serial").expectedRaw(), () -> TODAY);
        final Sofr sofr = new Sofr(new Handle<YieldTermStructure>(
                new FlatForward(TODAY, 0.0400, new Actual365Fixed())));
        final JSONArray cases = (JSONArray) reference.getCase("cases").expectedRaw();
        for (int i = 0; i < cases.length(); ++i) {
            final JSONObject cpp = cases.getJSONObject(i);
            final boolean simple = cpp.getBoolean("simple");
            final boolean telescopic = cpp.getBoolean("telescopic");
            final OvernightIndexedSwapIndex index = new OvernightIndexedSwapIndex("probe",
                    new Period(2, TimeUnit.Years), 2, new USDCurrency(), sofr, telescopic,
                    simple ? RateAveraging.Type.Simple : RateAveraging.Type.Compound);
            final OvernightIndexedSwap swap = index.underlyingOvernightIndexedSwap(TODAY);
            final String what = (simple ? "simple" : "compound") + (telescopic ? " telescopic " : " ");
            check.same(what + "fixings", cpp.get("n_fixings"),
                    () -> ((OvernightIndexedCoupon) swap.overnightLeg().get(0)).fixingDates().size());
            check.value(what + "overnight leg npv", cpp.get("overnight_leg_npv"), swap::overnightLegNPV);
            check.value(what + "fixing", cpp.get("fixing"), () -> index.fixing(TODAY));
        }
        check.assertNoDifference();
    }
}
