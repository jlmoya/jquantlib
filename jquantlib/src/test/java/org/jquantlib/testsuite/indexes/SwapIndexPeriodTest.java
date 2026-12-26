package org.jquantlib.testsuite.indexes;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.jquantlib.Settings;
import org.jquantlib.currencies.Europe.EURCurrency;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.OvernightIndexedSwapIndex;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.indexes.ibor.Eonia;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.junit.Before;
import org.junit.Test;

public class SwapIndexPeriodTest {
    private final Date fixing = new Date(3, 6, 2024);
    private final Period term = new Period(24, TimeUnit.Months);
    private final Period fixed = new Period(6, TimeUnit.Months);
    private Handle<YieldTermStructure> curve;

    @Before
    public void setUp() {
        final Date today = new Date(2, 1, 2024);
        new Settings().setEvaluationDate(today.clone());
        curve = new Handle<>(new FlatForward(today, 0.04, new Actual360()));
    }

    private SwapIndex index() {
        return new SwapIndex("Swap", term, 0, new EURCurrency(), new Target(), fixed,
                BusinessDayConvention.ModifiedFollowing, new Actual360(), new Euribor6M(curve));
    }

    @Test
    public void swapMaturityUsesTheOriginalTerm() {
        final var index = index();
        term.addAssign(new Period(1, TimeUnit.Years));
        assertEquals("Swap2Y Actual/360", index.name());
        assertEquals(new Date(3, 6, 2026), index.underlyingSwap(fixing).maturityDate());
    }

    @Test
    public void clonesKeepTheirOwnTerms() {
        final var index = index();
        term.addAssign(new Period(1, TimeUnit.Years));
        final var clone = index.clone(curve, curve);
        assertEquals("Swap2Y Actual/360", clone.name());
        assertEquals(new Date(3, 6, 2026), clone.underlyingSwap(fixing).maturityDate());
        final Period replacement = new Period(3, TimeUnit.Years);
        final var longer = clone.clone(replacement);
        replacement.addAssign(new Period(1, TimeUnit.Years));
        assertEquals("Swap3Y Actual/360", longer.name());
        assertEquals(new Date(3, 6, 2027), longer.underlyingSwap(fixing).maturityDate());
    }

    @Test
    public void overnightSwapUsesTheOriginalTerm() {
        final Period length = new Period(1, TimeUnit.Years);
        final var index = new OvernightIndexedSwapIndex("OIS", length, 0, new EURCurrency(), new Eonia(curve));
        length.addAssign(new Period(1, TimeUnit.Years));
        assertEquals(new Date(3, 6, 2025), index.underlyingOvernightIndexedSwap(fixing).maturityDate());
        assertEquals(new Date(3, 6, 2025), index.maturityDate(fixing));
    }

    @Test
    public void fixedLegInputCannotChangeTheCouponCount() {
        final var index = index();
        fixed.addAssign(new Period(6, TimeUnit.Months));
        assertEquals(4, index.underlyingSwap(fixing).fixedLeg().size());
        assertEquals(new Period(6, TimeUnit.Months), index.fixedLegTenor());
    }

    @Test
    public void fixedLegInspectorCannotChangeTheCouponCount() {
        final var index = index();
        index.fixedLegTenor().addAssign(new Period(6, TimeUnit.Months));
        assertEquals(4, index.underlyingSwap(fixing).fixedLeg().size());
        assertEquals(new Period(6, TimeUnit.Months), index.fixedLegTenor());
    }

    @Test
    public void returnedScheduleCannotChangeTheNextSwap() {
        final var index = index();
        final var swap = index.underlyingSwap(fixing);
        swap.fixedSchedule().tenor().addAssign(new Period(6, TimeUnit.Months));
        assertSame(swap, index.underlyingSwap(fixing));
        assertEquals(4, index.underlyingSwap(new Date(4, 6, 2024)).fixedLeg().size());
        assertEquals(new Period(6, TimeUnit.Months), index.fixedLegTenor());
    }
}
