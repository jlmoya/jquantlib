package org.jquantlib.testsuite.indexes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.jquantlib.SavedSettings;
import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.GBPCurrency;
import org.jquantlib.indexes.InflationIndex;
import org.jquantlib.indexes.UKRegion;
import org.jquantlib.indexes.YoYInflationIndex;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.quotes.Handle;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.Observer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

public class InflationIndexLagTest {
    private final SavedSettings backup = new SavedSettings();
    private final Period lag = new Period(12, TimeUnit.Months);
    private final ZeroInflationIndex zero = new ZeroInflationIndex("LagZero", new UKRegion(), false,
            Frequency.Monthly, lag, new GBPCurrency());
    private final YoYInflationIndex quoted = new YoYInflationIndex("LagYoY", new UKRegion(), false,
            Frequency.Monthly, lag, new GBPCurrency());
    private final YoYInflationIndex ratio = new YoYInflationIndex(zero);
    private int updates;
    private final Observer counter = () -> ++updates;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(new Date(16, Month.September, 2015));
        for ( final InflationIndex index : List.of(zero, quoted, ratio) ) {
            index.addObserver(counter);
        }
    }

    @After
    public void tearDown() {
        zero.clearFixings();
        quoted.clearFixings();
        backup.close();
    }

    @Test
    public void changingTheSuppliedLagKeepsTheHistoricalPeriod() {
        lag.addAssign(new Period(2, TimeUnit.Months));
        assertAvailability();
    }

    @Test
    public void changingReturnedLagsKeepsTheHistoricalPeriod() {
        final var zeroClone = zero.clone(new Handle<>());
        final var quotedClone = quoted.clone(new Handle<>());
        final var ratioClone = ratio.clone(new Handle<>());
        for ( final InflationIndex index : List.of(zero, quoted, ratio, zeroClone, quotedClone, ratioClone) ) {
            index.availabilityLag().addAssign(new Period(2, TimeUnit.Months));
        }
        assertAvailability();
        final Date august = new Date(1, Month.August, 2014);
        assertFalse(zeroClone.needsForecast(august));
        assertFalse(quotedClone.needsForecast(august));
        assertFalse(ratioClone.needsForecast(august));
        for ( final InflationIndex index : List.of(zeroClone, quotedClone, ratioClone) ) {
            assertEquals(12, index.availabilityLag().length());
            assertEquals(TimeUnit.Months, index.availabilityLag().units());
        }
    }

    private void assertAvailability() {
        final Date august = new Date(1, Month.August, 2014);
        final Date september = new Date(1, Month.September, 2014);
        final Date october = new Date(1, Month.October, 2014);
        assertEquals(0, updates);
        assertFalse("August must be historical", zero.needsForecast(august));
        assertFalse(quoted.needsForecast(august));
        assertFalse(ratio.needsForecast(august));
        for ( final InflationIndex index : List.of(zero, quoted, ratio) ) {
            assertEquals(12, index.availabilityLag().length());
            assertEquals(TimeUnit.Months, index.availabilityLag().units());
        }
        assertTrue(zero.needsForecast(september));
        assertTrue(quoted.needsForecast(september));
        assertTrue(ratio.needsForecast(september));
        zero.addFixing(september, 123.0);
        quoted.addFixing(september, 0.025);
        assertEquals(3, updates);
        assertFalse(zero.needsForecast(september));
        assertFalse(quoted.needsForecast(september));
        assertFalse(ratio.needsForecast(september));
        assertEquals(123.0, zero.fixing(september), 0.0);
        assertEquals(0.025, quoted.fixing(september), 0.0);
        assertTrue(zero.needsForecast(october));
        assertTrue(quoted.needsForecast(october));
        assertTrue(ratio.needsForecast(october));
    }
}
