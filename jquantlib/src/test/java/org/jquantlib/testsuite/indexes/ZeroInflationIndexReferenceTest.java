/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.indexes;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.IndexManager;
import org.jquantlib.indexes.ZeroInflationIndex;
import org.jquantlib.indexes.inflation.UKRPI;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.ZeroInflationTermStructure;
import org.jquantlib.termstructures.inflation.InterpolatedZeroInflationCurve;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/** Stored and forecast fixings of a {@link ZeroInflationIndex}, see zero_inflation_fixing_probe. */
public class ZeroInflationIndexReferenceTest {

    private static final ReferenceReader REFERENCE = ReferenceReader.load("indexes/zero_inflation_fixing");

    private final Date savedDate = new Settings().evaluationDate().clone();
    private final Date today = new Date(13, Month.August, 2007);
    private final ReferenceCheck check = new ReferenceCheck();
    private ZeroInflationIndex index;

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(today);
        IndexManager.getInstance().clearHistories();
        index = new UKRPI(Frequency.Monthly, false, false);
    }

    @After
    public void restore() {
        IndexManager.getInstance().clearHistories();
        new Settings().setEvaluationDate(savedDate);
    }

    @Test
    public void fixingsMatchCpp() {
        check.error("last date without fixings", REFERENCE.getCase("last_date_without_fixings").expectedRaw(),
                index::lastFixingDate);
        index.addFixing(new Date(1, Month.January, 2007), 201.6);
        index.addFixing(new Date(1, Month.June, 2007), 207.3);
        look("until_june");
        index.addFixing(new Date(31, Month.July, 2007), 206.1);
        look("until_july");
        check.date("last date", REFERENCE.getCase("last_date").expectedRaw(), index::lastFixingDate);
        check.assertNoDifference();
    }

    private void look(final String name) {
        final JSONObject cpp = (JSONObject) REFERENCE.getCase(name).expectedRaw();
        fixings(name + " base July", cpp.getJSONArray("base_july"), curve(new Date(1, Month.July, 2007)));
        fixings(name + " base August", cpp.getJSONArray("base_august"), curve(new Date(1, Month.August, 2007)));
        fixings(name + " no curve", cpp.getJSONArray("no_curve"), new Handle<ZeroInflationTermStructure>());
    }

    private void fixings(final String what, final JSONArray cpp, final Handle<ZeroInflationTermStructure> curve) {
        final ZeroInflationIndex linked = index.clone(curve);
        for (int i = 0; i < cpp.length(); i++) {
            final JSONObject expected = cpp.getJSONObject(i);
            final Date date = new Date(expected.getLong("date"));
            final String at = what + " " + date;
            check.same(at + " needs forecast", expected.get("needs_forecast"), () -> linked.needsForecast(date));
            if (expected.get("fixing") instanceof Number) {
                check.value(at, expected.get("fixing"), () -> linked.fixing(date));
            } else {
                check.error(at, expected.get("fixing"), () -> linked.fixing(date));
            }
        }
    }

    private Handle<ZeroInflationTermStructure> curve(final Date base) {
        return new Handle<ZeroInflationTermStructure>(new InterpolatedZeroInflationCurve<>(Linear.class, today,
                new Date[] { base, new Date(1, Month.July, 2010), new Date(1, Month.July, 2017) },
                new double[] { 0.031, 0.027, 0.034 }, Frequency.Monthly,
                new Thirty360(Thirty360.Convention.BondBasis)));
    }
}
