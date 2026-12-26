/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.indexes;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.Settings;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.inflation.EUHICP;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.junit.Test;

/** Stored, missing and cleared fixings, by the rules of C++ {@code index.hpp} and {@code interestrateindex.cpp}. */
public class PastFixingsTest {

    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Date YESTERDAY = new Date(15, 9, 2015);

    @Test
    public void testClearedHistoryIsEmpty() {
        final IborIndex euribor = new Euribor6M();
        euribor.addFixing(YESTERDAY, 0.01);
        assertTrue(euribor.hasHistoricalFixing(YESTERDAY));
        IndexManager.getInstance().clearHistories();
        assertTrue(euribor.timeSeries().isEmpty());
        assertFalse(euribor.hasHistoricalFixing(YESTERDAY));
        assertEquals(Constants.NULL_REAL, euribor.pastFixing(YESTERDAY), 0.0);
        euribor.addFixing(YESTERDAY, 0.02);
        assertEquals(0.02, euribor.fixing(YESTERDAY), 0.0);
    }

    @Test
    public void testMissingFixing() {
        new Settings().setEvaluationDate(TODAY.clone());
        final IborIndex euribor = new Euribor6M(
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.03, new Actual365Fixed())));
        final LibraryException e = assertThrows(LibraryException.class, () -> euribor.fixing(YESTERDAY));
        assertEquals("Missing Euribor6M Actual/360 fixing for September 15th, 2015", e.getMessage());

        // today's can be forecast, unless it is enforced
        final double forecast = euribor.fixing(TODAY);
        assertTight(0.029811458566774765, forecast, 0.001);
        new Settings().setEnforcesTodaysHistoricFixings(true);
        assertThrows(LibraryException.class, () -> euribor.fixing(TODAY));
        assertEquals(forecast, euribor.fixing(TODAY, true), 0.0);
        euribor.addFixing(TODAY, 0.02);
        assertEquals(0.02, euribor.fixing(TODAY), 0.0);
        assertEquals(forecast, euribor.fixing(TODAY, true), 0.0);
    }

    @Test
    public void testFixingOfAnInflationPeriod() {
        final EUHICP hicp = new EUHICP();
        assertEquals(Constants.NULL_REAL, hicp.pastFixing(new Date(20, 5, 2015)), 0.0);
        hicp.addFixing(new Date(1, 5, 2015), 105.5);
        assertEquals(105.5, hicp.pastFixing(new Date(20, 5, 2015)), 0.0);
    }

    @Test
    public void testTextOfADate() {
        assertEquals("September 1st, 2015", new Date(1, 9, 2015).toString());
        assertEquals("September 12th, 2015", new Date(12, 9, 2015).toString());
        assertEquals("September 22nd, 2015", new Date(22, 9, 2015).toString());
        assertEquals("null date", new Date().toString());
    }
}
