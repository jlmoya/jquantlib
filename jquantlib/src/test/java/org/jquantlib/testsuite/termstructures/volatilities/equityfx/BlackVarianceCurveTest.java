package org.jquantlib.testsuite.termstructures.volatilities.equityfx;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.termstructures.volatilities.BlackVarianceCurve;
import org.jquantlib.termstructures.volatilities.equityfx.BlackVolTimeExtrapolation;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

/** BlackVarianceCurve against C++, see black_variance_curve_probe. A null variance stands for an error in C++. */
public class BlackVarianceCurveTest {

    private static final ReferenceReader REFERENCE =
            ReferenceReader.load("termstructures/volatility/equityfx/black_variance_curve");
    private static final Date TODAY = new Date(15, Month.January, 2026);

    @Test
    public void variancesMatchCpp() {
        for (final String name : REFERENCE.caseNames()) {
            final JSONObject in = REFERENCE.getCase(name).inputs();
            final JSONArray days = in.getJSONArray("days");
            final Date[] dates = new Date[days.length()];
            final double[] vols = new double[days.length()];
            for (int i = 0; i < dates.length; i++) {
                dates[i] = TODAY.add(days.getInt(i));
                vols[i] = in.getJSONArray("vols").getDouble(i);
            }
            final BlackVarianceCurve curve = new BlackVarianceCurve(TODAY, dates, vols, new Actual365Fixed(), false,
                    BlackVolTimeExtrapolation.Type.valueOf(in.getString("type")));

            final JSONArray expected = ((JSONObject) REFERENCE.getCase(name).expectedRaw()).getJSONArray("variances");
            for (int i = 0; i < expected.length(); i++) {
                final double t = in.getJSONArray("times").getDouble(i);
                if (expected.isNull(i)) {
                    assertThrows(name + " at " + t, LibraryException.class, () -> curve.blackVariance(t, 100.0, true));
                } else {
                    final double actual = curve.blackVariance(t, 100.0, true);
                    assertTrue(name + " at " + t + ": expected " + expected.getDouble(i) + ", got " + actual,
                            Tolerance.tight(actual, expected.getDouble(i)));
                }
            }
        }
    }

    @Test
    public void volatilityIsFlatAfterTheLastDateByDefault() {
        final BlackVarianceCurve curve = new BlackVarianceCurve(TODAY, new Date[] { TODAY.add(365), TODAY.add(730) },
                new double[] { 0.20, 0.25 }, new Actual365Fixed());
        assertEquals(0.25, curve.blackVol(5.0, 100.0, true), 1.0e-14);
    }
}
