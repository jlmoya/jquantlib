/*
 Copyright (C) 2026 JQuantLib migration contributors.
 */
package org.jquantlib.testsuite.termstructures.volatilities;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.termstructures.volatilities.SabrInterpolatedSmileSection;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.ReferenceReader.Case;
import org.jquantlib.testsuite.util.Tolerance;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.json.JSONObject;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.fail;

/**
 * Probe-driven tests for {@link SabrInterpolatedSmileSection}.
 *
 * <p>Five scenario groups (A–E) mirror the C++ probe.
 * <p>Evaluation date matches probe: 2020-01-01; expiry: 2021-01-02 (T = 367/365).
 *
 * @see SabrInterpolatedSmileSection
 */
public class SabrInterpolatedSmileSectionTest {

    private static final String REF_GROUP =
            "termstructures/volatility/sabr_interpolated_smile_section";

    private static final Date EVAL_DATE = new Date(1, Month.January, 2020);
    private static final Date EX_DATE   = new Date(2, Month.January, 2021);
    private static final Actual365Fixed DC = new Actual365Fixed();

    // -----------------------------------------------------------------------
    // Section builders — must exactly match probe construction
    // -----------------------------------------------------------------------

    /** Scenario A: 7 strikes, unshifted, all params free */
    private static SabrInterpolatedSmileSection buildA() {
        double[] strikes = {0.02, 0.03, 0.04, 0.05, 0.06, 0.07, 0.08};
        double[] vols    = {0.25, 0.22, 0.20, 0.20, 0.21, 0.22, 0.24};
        return new SabrInterpolatedSmileSection(
                EX_DATE, 0.05, strikes, false, 0.20, vols,
                0.20, 0.50, 0.40, 0.00,
                false, false, false, false, true,
                null, null, DC, 0.0);
    }

    /** Scenario B: same market data, beta FIXED = 0.50 */
    private static SabrInterpolatedSmileSection buildB() {
        double[] strikes = {0.02, 0.03, 0.04, 0.05, 0.06, 0.07, 0.08};
        double[] vols    = {0.25, 0.22, 0.20, 0.20, 0.21, 0.22, 0.24};
        return new SabrInterpolatedSmileSection(
                EX_DATE, 0.05, strikes, false, 0.20, vols,
                0.20, 0.50, 0.40, 0.00,
                false, true, false, false, true,
                null, null, DC, 0.0);
    }

    /** Scenario C: shifted (shift=0.02), 6 strikes, all free */
    private static SabrInterpolatedSmileSection buildC() {
        double[] strikes = {-0.01, 0.00, 0.01, 0.02, 0.03, 0.04};
        double[] vols    = { 0.20, 0.18, 0.16, 0.15, 0.16, 0.18};
        return new SabrInterpolatedSmileSection(
                EX_DATE, 0.02, strikes, false, 0.15, vols,
                0.20, 0.50, 0.40, 0.00,
                false, false, false, false, true,
                null, null, DC, 0.02);
    }

    /** Scenario D: minimal 4 strikes, all free */
    private static SabrInterpolatedSmileSection buildD() {
        double[] strikes = {0.03, 0.04, 0.05, 0.07};
        double[] vols    = {0.22, 0.20, 0.20, 0.23};
        return new SabrInterpolatedSmileSection(
                EX_DATE, 0.05, strikes, false, 0.20, vols,
                0.20, 0.50, 0.40, 0.00,
                false, false, false, false, true,
                null, null, DC, 0.0);
    }

    /** Scenario E: higher-vol, wider moneyness */
    private static SabrInterpolatedSmileSection buildE() {
        double[] strikes = {0.01, 0.02, 0.03, 0.05, 0.07, 0.09, 0.12};
        double[] vols    = {0.40, 0.35, 0.31, 0.30, 0.32, 0.36, 0.42};
        return new SabrInterpolatedSmileSection(
                EX_DATE, 0.05, strikes, false, 0.30, vols,
                0.20, 0.50, 0.40, 0.00,
                false, false, false, false, true,
                null, null, DC, 0.0);
    }

    // -----------------------------------------------------------------------
    // Single @Test — collect all failures
    // -----------------------------------------------------------------------

    @Test
    public void testSabrInterpolatedSmileSectionAgainstCppReference() {
        // Set evaluation date to match probe
        new Settings().setEvaluationDate(EVAL_DATE);

        final ReferenceReader ref = ReferenceReader.load(REF_GROUP);
        final List<String> failures = new ArrayList<>();

        // Build each section once (lazy — calibration deferred to first access)
        final SabrInterpolatedSmileSection secA = buildA();
        final SabrInterpolatedSmileSection secB = buildB();
        final SabrInterpolatedSmileSection secC = buildC();
        final SabrInterpolatedSmileSection secD = buildD();
        final SabrInterpolatedSmileSection secE = buildE();

        for (String caseName : ref.caseNames()) {
            final Case c = ref.getCase(caseName);
            // expected is always a JSONObject {"value": ..., ["strike": ...]}
            final JSONObject expObj = (JSONObject) c.expectedRaw();
            final double cppVal = expObj.getDouble("value");
            final double strike = expObj.has("strike") ? expObj.getDouble("strike") : Double.NaN;

            double javaVal;
            try {
                javaVal = evalCase(caseName, strike, secA, secB, secC, secD, secE);
            } catch (Exception ex) {
                failures.add(caseName + ": EXCEPTION — " + ex.getMessage());
                continue;
            }

            // endCriteria: exact integer comparison
            if (caseName.endsWith("_endCriteria")) {
                final int cppInt  = (int) cppVal;
                final int javaInt = (int) javaVal;
                if (cppInt != javaInt) {
                    failures.add(String.format("%s: endCriteria mismatch: cpp=%d java=%d",
                            caseName, cppInt, javaInt));
                }
                continue;
            }

            // Structural geometry: TIGHT tier (exact by construction)
            if (caseName.equals("C_maxError") || caseName.endsWith("_atmLevel") || caseName.endsWith("_minStrike")
                    || caseName.endsWith("_maxStrike")) {
                if (!Tolerance.tight(javaVal, cppVal)) {
                    failures.add(String.format(
                            "%s: TIGHT fail: cpp=%.15e java=%.15e diff=%.3e",
                            caseName, cppVal, javaVal, Math.abs(javaVal - cppVal)));
                }
                continue;
            }

            final double tight = Math.max(1e-14, 1e-12 * Math.abs(cppVal));
            // One ulp in a quote (A, D) or strike (E) moves the C++ fits by
            // 1.0e-9, 1.5e-9 and 3.4e-9 absolute. RMS errors move by 6e-14 and 4e-14 in A and D.
            final double limit = switch (caseName.charAt(0)) {
                case 'A' -> caseName.endsWith("_rmsError") ? 6e-14 : 1.1e-9;
                case 'B', 'C' -> tight;
                case 'D' -> caseName.endsWith("_rmsError") ? 4e-14 : 1.6e-9;
                case 'E' -> caseName.endsWith("_rmsError") || caseName.endsWith("_beta") ? tight : 3.5e-9;
                default -> throw new IllegalArgumentException(caseName);
            };
            if (!(Math.abs(javaVal - cppVal) <= limit)) {
                failures.add(String.format(
                        "%s: fit mismatch: cpp=%.15e java=%.15e diff=%.3e",
                        caseName, cppVal, javaVal, Math.abs(javaVal - cppVal)));
            }
        }

        if (!failures.isEmpty()) {
            final StringBuilder sb = new StringBuilder(
                    "SabrInterpolatedSmileSection: " + failures.size() + " failure(s):\n");
            for (String f : failures) {
                sb.append("  ").append(f).append('\n');
            }
            fail(sb.toString());
        }
    }

    // -----------------------------------------------------------------------
    // Dispatch helper
    // -----------------------------------------------------------------------

    private static double evalCase(
            final String name,
            final double strike,
            final SabrInterpolatedSmileSection secA,
            final SabrInterpolatedSmileSection secB,
            final SabrInterpolatedSmileSection secC,
            final SabrInterpolatedSmileSection secD,
            final SabrInterpolatedSmileSection secE) {

        final SabrInterpolatedSmileSection sec;
        if (name.startsWith("A_"))      sec = secA;
        else if (name.startsWith("B_")) sec = secB;
        else if (name.startsWith("C_")) sec = secC;
        else if (name.startsWith("D_")) sec = secD;
        else if (name.startsWith("E_")) sec = secE;
        else throw new IllegalArgumentException("Unknown scenario prefix: " + name);

        if (name.endsWith("_alpha"))       return sec.alpha();
        if (name.endsWith("_beta"))        return sec.beta();
        if (name.endsWith("_nu"))          return sec.nu();
        if (name.endsWith("_rho"))         return sec.rho();
        if (name.endsWith("_rmsError"))    return sec.rmsError();
        if (name.endsWith("_maxError"))    return sec.maxError();
        if (name.endsWith("_endCriteria")) return sec.endCriteria().ordinal();
        if (name.endsWith("_atmLevel"))    return sec.atmLevel();
        if (name.endsWith("_minStrike"))   return sec.minStrike();
        if (name.endsWith("_maxStrike"))   return sec.maxStrike();
        if (name.contains("_vol_"))        return sec.volatility(strike);
        if (name.contains("_var_"))        return sec.variance(strike);

        throw new IllegalArgumentException("Unrecognized case name: " + name);
    }
}
