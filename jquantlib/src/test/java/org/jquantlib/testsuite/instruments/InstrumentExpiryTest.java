/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.instruments;

import static org.junit.Assert.assertEquals;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.exercise.BermudanExercise;
import org.jquantlib.exercise.EuropeanExercise;
import org.jquantlib.exercise.Exercise;
import org.jquantlib.experimental.finitedifferences.VanillaVPPOption;
import org.jquantlib.indexes.ibor.Sofr;
import org.jquantlib.instruments.BarrierType;
import org.jquantlib.instruments.BasketOption;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.BondForward;
import org.jquantlib.instruments.Instrument;
import org.jquantlib.instruments.MaxBasketPayoff;
import org.jquantlib.instruments.Option;
import org.jquantlib.instruments.OvernightIndexFuture;
import org.jquantlib.instruments.PlainVanillaPayoff;
import org.jquantlib.instruments.Position;
import org.jquantlib.instruments.SwingExercise;
import org.jquantlib.instruments.TwoAssetBarrierOption;
import org.jquantlib.instruments.VanillaOption;
import org.jquantlib.instruments.VanillaStorageOption;
import org.jquantlib.instruments.VanillaSwingOption;
import org.jquantlib.instruments.VarianceSwap;
import org.jquantlib.instruments.WriterExtensibleOption;
import org.jquantlib.instruments.bonds.ZeroCouponBond;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.calendars.NullCalendar;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Test;

/**
 * Compares with C++ whether instruments whose last date is yesterday, today or tomorrow are expired: the last date
 * itself counts as gone unless the settings include the events of the reference date.
 */
public class InstrumentExpiryTest {

    private final Date today = new Date(12, Month.May, 2025);

    @After
    public void tearDown() {
        new Settings().setIncludeReferenceDateEvents(false);
    }

    @Test
    public void testAgainstCpp() {
        final ReferenceReader reference = ReferenceReader.load("instruments/expiry");
        new Settings().setEvaluationDate(today);
        for (final boolean include : new boolean[] { false, true }) {
            new Settings().setIncludeReferenceDateEvents(include);
            for (int days = -1; days <= 1; ++days) {
                final String name = (include ? "included" : "default") + days;
                final JSONObject expected = (JSONObject) reference.getCase(name).expectedRaw();
                final Map<String, Instrument> instruments = instruments(today.add(days));
                assertEquals(expected.keySet(), instruments.keySet());
                final Map<String, Object> actual = new TreeMap<String, Object>();
                instruments.forEach((key, instrument) -> actual.put(key, instrument.isExpired()));
                assertEquals(name, new TreeMap<String, Object>(expected.toMap()), actual);
            }
        }
    }

    private Map<String, Instrument> instruments(final Date last) {
        final Date start = today.sub(30);
        final Date[] dates = { start, last };
        final PlainVanillaPayoff payoff = new PlainVanillaPayoff(Option.Type.Call, 100.0);
        final Exercise european = new EuropeanExercise(last);
        final SwingExercise swing = new SwingExercise(dates);
        final Bond bond = new ZeroCouponBond(0, new NullCalendar(), 100.0, today.add(1000));
        final Map<String, Instrument> all = new HashMap<String, Instrument>();
        all.put("vanilla", new VanillaOption(payoff, european));
        all.put("basket", new BasketOption(new MaxBasketPayoff(payoff), european));
        all.put("writerExtensible",
                new WriterExtensibleOption(payoff, new EuropeanExercise(start), payoff, european));
        all.put("varianceSwap", new VarianceSwap(Position.Long, 0.04, 100.0, start, last));
        all.put("swing", new VanillaSwingOption(payoff, swing, 0, 1));
        all.put("storage", new VanillaStorageOption(new BermudanExercise(dates), 50, 0, 1));
        all.put("twoAssetBarrier", new TwoAssetBarrierOption(BarrierType.DownOut, 90.0, payoff, european));
        all.put("vpp", new VanillaVPPOption(2.5, 8, 40, 6, 2, 20, 100, swing));
        all.put("overnightFuture", new OvernightIndexFuture(new Sofr(), start, last));
        all.put("bondForward", new BondForward(start, last, Position.Long, 100.0, 0, new Actual365Fixed(),
                new NullCalendar(), BusinessDayConvention.Unadjusted, bond));
        all.put("bondForwardTwoDays", new BondForward(start, last.add(2), Position.Long, 100.0, 2,
                new Actual365Fixed(), new NullCalendar(), BusinessDayConvention.Unadjusted, bond));
        return all;
    }
}
