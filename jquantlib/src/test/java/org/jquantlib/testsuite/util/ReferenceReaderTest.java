package org.jquantlib.testsuite.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Test;

public class ReferenceReaderTest {

    private static ReferenceReader.Case scalar(String token) {
        final JSONObject row = new JSONObject("{\"expected\":" + token + "}");
        return new ReferenceReader.Case("scalar", null, row.get("expected"));
    }

    @Test
    public void preservesZeroSigns() {
        for (String token : new String[] {"-0", "-0.0", "0", "0.0"}) {
            final long expectedBits = token.startsWith("-") ? Long.MIN_VALUE : 0L;
            assertEquals(token, expectedBits, Double.doubleToRawLongBits(scalar(token).expectedDouble()));
        }
    }

    @Test
    public void loadsSignedZeroAndLargeIntegerOperands() {
        final ReferenceReader swaps = ReferenceReader.load("instruments/swap_result_availability");
        final JSONObject results = (JSONObject) swaps.getCase("VanillaSwap/fixed leg over").expectedRaw();
        assertEquals(Long.MIN_VALUE, Double.doubleToRawLongBits(results.getDouble("fixedLegNPV")));

        final ReferenceReader qint = ReferenceReader.load("math/transcendental/qint64");
        assertEquals(Long.MAX_VALUE, qint.getCase("mul2_max_pos_int").inputs().getLong("b"));
        assertEquals(-Long.MAX_VALUE, qint.getCase("mul2_min_neg_int").inputs().getLong("b"));
    }

    @Test
    public void readsExactLongs() {
        assertEquals(Long.MAX_VALUE, scalar("9223372036854775807").expectedLong());
        assertEquals(Long.MAX_VALUE - 1, scalar("9223372036854775806").expectedLong());
        assertEquals(Long.MIN_VALUE, scalar("-9223372036854775808").expectedLong());
        assertEquals(367L, scalar("367.00").expectedLong());
    }

    @Test
    public void rejectsFractionalLongs() {
        assertThrows(ArithmeticException.class, scalar("1.5")::expectedLong);
    }

    @Test
    public void rejectsOutOfRangeLongs() {
        assertThrows(ArithmeticException.class, scalar("9223372036854775808")::expectedLong);
        assertThrows(ArithmeticException.class, scalar("-9223372036854775809")::expectedLong);
    }

    @Test
    public void loadsSmokeTestReference() {
        final ReferenceReader ref = ReferenceReader.load("_smoke_test");
        assertEquals("_smoke_test", ref.testGroup());
        assertEquals("1.44.1", ref.cppVersion());
        assertEquals("_smoke_test_probe", ref.generatedBy());
        assertTrue(ref.caseNames().contains("qlVersion"));
        assertTrue(ref.caseNames().contains("epochSerial"));
    }

    @Test
    public void smokeTestCaseExpectedValues() {
        final ReferenceReader ref = ReferenceReader.load("_smoke_test");
        assertEquals("1.44.1", ref.getCase("qlVersion").expectedString());
        // The exact epoch serial is QuantLib's internal convention; we just
        // assert it's a positive integer reasonable for 1-Jan-1901.
        final long serial = ref.getCase("epochSerial").expectedLong();
        assertTrue(serial > 0);
        assertTrue(serial < 100_000);
    }
}
