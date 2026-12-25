/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.experimental.credit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.credit.AssetSwapHelper;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.RelinkableHandle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Compares {@link AssetSwapHelper} with C++. Reference:
 * {@code migration-harness/cpp/probes/experimental/credit/asset_swap_helper_probe.cpp}.
 */
public class AssetSwapHelperTest {

    private Date savedDate;

    @Before
    public void setUp() {
        savedDate = new Settings().evaluationDate().clone();
        new Settings().setEvaluationDate(new Date(15, Month.January, 2026));
    }

    @After
    public void tearDown() {
        new Settings().setEvaluationDate(savedDate);
    }

    private static AssetSwapHelper helper(final int years, final double recovery) {
        final Handle<Quote> spread = new Handle<Quote>(new SimpleQuote(0.005));
        final RelinkableHandle<YieldTermStructure> discounts = new RelinkableHandle<YieldTermStructure>(
                new FlatForward(0, new Target(), 0.04, new Actual365Fixed()));
        return new AssetSwapHelper(spread, new Period(years, TimeUnit.Years), 2, new Target(),
                new Period(6, TimeUnit.Months), BusinessDayConvention.ModifiedFollowing, new Actual360(),
                new Period(3, TimeUnit.Months), BusinessDayConvention.ModifiedFollowing, new Actual360(),
                recovery, discounts);
    }

    @Test
    public void impliedQuoteRequiresTermStructure() {
        final LibraryException e = assertThrows(LibraryException.class, () -> helper(3, 0.4).impliedQuote());
        assertTrue(e.getMessage(), e.getMessage().contains("default term structure not set"));
    }

    @Test
    public void datesAndQuotesMatchCpp() {
        final ReferenceReader ref = ReferenceReader.load("experimental/credit/asset_swap_helper");
        final List<String> failures = new ArrayList<>();
        for (final String name : ref.caseNames()) {
            final JSONObject in = ref.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) ref.getCase(name).expectedRaw();
            new Settings().setEvaluationDate(new Date(15, Month.January, 2026));
            final AssetSwapHelper helper = helper(in.getInt("years"), in.getDouble("recovery"));
            helper.setTermStructure(
                    new FlatHazardRate(0, new Target(), in.getDouble("hazard"), new Actual365Fixed()));
            compare(failures, name, helper, cpp, "earliest", "latest", "quote");
            new Settings().setEvaluationDate(new Date(27, Month.February, 2026));
            compare(failures, name, helper, cpp, "laterEarliest", "laterLatest", "laterQuote");
        }
        if (!failures.isEmpty()) {
            fail(failures.size() + " differences\n" + String.join("\n", failures));
        }
    }

    private static void compare(final List<String> failures, final String name, final AssetSwapHelper helper,
                                final JSONObject cpp, final String earliest, final String latest,
                                final String quote) {
        assertEquals(name + " " + earliest, cpp.getLong(earliest), helper.earliestDate().serialNumber());
        assertEquals(name + " " + latest, cpp.getLong(latest), helper.latestDate().serialNumber());
        final double java = helper.impliedQuote();
        if (!Tolerance.tight(java, cpp.getDouble(quote))) {
            failures.add(name + " " + quote + ": " + java + ", C++ " + cpp.getDouble(quote));
        }
    }
}
