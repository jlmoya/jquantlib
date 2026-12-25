/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.experimental.credit;

import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.experimental.credit.RiskyAssetSwap;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.calendars.Target;
import org.json.JSONObject;
import org.junit.Test;

/** Reference: {@code migration-harness/cpp/probes/experimental/credit/risky_asset_swap_probe.cpp}. */
public class RiskyAssetSwapTest {

    private static final Date TODAY = new Date(16, 9, 2015);
    private static final Date END = new Date(18, 9, 2017);

    private static Schedule schedule(final Frequency frequency) {
        return new Schedule(TODAY.clone(), END.clone(), new Period(frequency), new Target(),
                BusinessDayConvention.Following, BusinessDayConvention.Following, DateGeneration.Rule.Forward, false);
    }

    @Test
    public void expiryFollowsTheSettingForTheReferenceDate() {
        final ReferenceReader reference = ReferenceReader.load("experimental/credit/risky_asset_swap");
        final ReferenceCheck check = new ReferenceCheck();
        final Settings settings = new Settings();
        settings.setEvaluationDate(TODAY.clone());
        final Handle<YieldTermStructure> discount =
                new Handle<>(new FlatForward(TODAY.clone(), 0.03, new Actual365Fixed()));
        final Handle<DefaultProbabilityTermStructure> probability =
                new Handle<>(new FlatHazardRate(TODAY.clone(), 0.02, new Actual360()));
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            settings.setIncludeReferenceDateEvents(in.getBoolean("include"));
            final Schedule fixedLeg = in.getLong("end") == END.serialNumber() ? schedule(Frequency.Annual)
                    : new Schedule(List.of(TODAY.clone(), TODAY.clone()));
            final RiskyAssetSwap swap = new RiskyAssetSwap(true, 100.0, fixedLeg, schedule(Frequency.Semiannual),
                    new Thirty360(Thirty360.Convention.BondBasis), new Actual360(), 0.01, 0.4, discount, probability,
                    0.05);
            check.same(name + ": expired", cpp.get("expired"), swap::isExpired);
            check.value(name + ": NPV", cpp.get("npv"), swap::NPV);
            if (cpp.has("fairSpread")) {
                check.value(name + ": fair spread", cpp.get("fairSpread"), swap::fairSpread);
            }
        }
        check.assertNoDifference();
    }
}
