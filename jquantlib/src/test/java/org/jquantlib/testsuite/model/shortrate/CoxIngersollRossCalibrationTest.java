/*
 Copyright (C) 2026 JQuantLib migration contributors.
 */
package org.jquantlib.testsuite.model.shortrate;

import org.jquantlib.instruments.Option;
import org.jquantlib.model.shortrate.onefactormodels.CoxIngersollRoss;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.testsuite.util.ReferenceReader.Case;
import org.jquantlib.testsuite.util.Tolerance;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.fail;

/** CIR bond and option prices against QuantLib v1.44.1 (coxingersollross.cpp, lines 64–123). */
public class CoxIngersollRossCalibrationTest {

    @Test
    public void discountBondFingerprint_matchesCpp() {
        final ReferenceReader reader = ReferenceReader.load("model/shortrate/coxingersollross_calibration");
        final Case c = reader.getCase("cir_discountbond_fingerprint");
        final JSONObject in = c.inputs();

        final double r0 = in.getDouble("r0");
        // CIR Java ctor order: (r0, theta, k, sigma).
        final CoxIngersollRoss model = new CoxIngersollRoss(
                r0, in.getDouble("theta"), in.getDouble("k"), in.getDouble("sigma"));
        final double strike = in.getDouble("strike");

        final JSONObject exp = (JSONObject) c.expectedRaw();
        final JSONArray samples = exp.getJSONArray("samples");
        for (int i = 0; i < samples.length(); i++) {
            final JSONObject s = samples.getJSONObject(i);
            final double t = s.getDouble("t");
            final double T = s.getDouble("T");
            final double expDiscount = s.getDouble("discountBond");
            final double gotDiscount = model.discountBond(t, T, r0);
            if (!Tolerance.tight(gotDiscount, expDiscount)) {
                fail("discountBond[" + i + "] (t=" + t + ", T=" + T + "): exp="
                        + expDiscount + " got=" + gotDiscount);
            }

            // At T=1 the C++ call and put move by 4.3632e-14 and 4.7407e-14 across macOS and Linux.
            final double optionTol = T == 1.0 ? 4.8e-14 : 1.0e-14;
            final double expCall = s.getDouble("discountBondOptionCall");
            final double gotCall = model.discountBondOption(Option.Type.Call, strike, t, T);
            if (!Double.isFinite(gotCall) || Math.abs(gotCall - expCall) > optionTol) {
                fail("discountBondOptionCall[" + i + "] (t=" + t + ", T=" + T
                        + "): exp=" + expCall + " got=" + gotCall
                        + " diff=" + Math.abs(gotCall - expCall));
            }

            final double expPut = s.getDouble("discountBondOptionPut");
            final double gotPut = model.discountBondOption(Option.Type.Put, strike, t, T);
            if (!Double.isFinite(gotPut) || Math.abs(gotPut - expPut) > optionTol) {
                fail("discountBondOptionPut[" + i + "] (t=" + t + ", T=" + T
                        + "): exp=" + expPut + " got=" + gotPut
                        + " diff=" + Math.abs(gotPut - expPut));
            }
        }
    }
}
