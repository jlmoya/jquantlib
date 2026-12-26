/*
 Copyright (C) 2026 Jose Moya

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/
*/

package org.jquantlib.testsuite.errors;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.AveragingMultipleResetsPricer;
import org.jquantlib.cashflow.CompoundingMultipleResetsPricer;
import org.jquantlib.cashflow.FloatingRateCouponPricer;
import org.jquantlib.cashflow.RangeAccrualPricerByBgm;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.experimental.volatility.NoArbSabrInterpolation;
import org.jquantlib.experimental.volatility.SviInterpolation;
import org.jquantlib.experimental.volatility.ZabrInterpolation;
import org.jquantlib.indexes.EURLibor;
import org.jquantlib.indexes.Euribor;
import org.jquantlib.indexes.Euribor365;
import org.jquantlib.indexes.ibor.Bbsw;
import org.jquantlib.indexes.ibor.Bibor;
import org.jquantlib.indexes.ibor.Bkbm;
import org.jquantlib.indexes.ibor.USDLibor;
import org.jquantlib.math.distributions.BivariateCumulativeNormalDistributionDr78;
import org.jquantlib.math.distributions.BivariateCumulativeNormalDistributionWe04DP;
import org.jquantlib.math.interpolations.Interpolation;
import org.jquantlib.math.interpolations.SABRInterpolation;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.termstructures.volatilities.BlackVarianceCurve;
import org.jquantlib.termstructures.volatilities.FlatSmileSection;
import org.jquantlib.termstructures.volatilities.SabrSmileSection;
import org.jquantlib.termstructures.volatilities.SmileSection;
import org.jquantlib.termstructures.volatilities.SmileSectionUtils;
import org.jquantlib.testsuite.util.ReferenceCheck;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * The messages of calls that C++ declares and refuses, or refuses for these arguments. Expected values:
 * {@code migration-harness/cpp/probes/errors/refusals_probe.cpp}.
 */
public class RefusalsReferenceTest {

    private static final Date TODAY = new Date(16, Month.September, 2015);

    private final ReferenceReader reference = ReferenceReader.load("errors/refusals");
    private final ReferenceCheck check = new ReferenceCheck();

    @Before
    public void setUp() {
        new Settings().setEvaluationDate(TODAY);
    }

    private JSONObject expected(final String name) {
        return (JSONObject) reference.getCase(name).expectedRaw();
    }

    private void optionlets(final String name, final FloatingRateCouponPricer pricer) {
        final JSONObject cpp = expected(name);
        if (cpp.has("swapletPrice")) {
            check.error(name + "/swapletPrice", cpp.get("swapletPrice"), pricer::swapletPrice);
        }
        check.error(name + "/capletPrice", cpp.get("capletPrice"), () -> pricer.capletPrice(0.03));
        check.error(name + "/capletRate", cpp.get("capletRate"), () -> pricer.capletRate(0.03));
        check.error(name + "/floorletPrice", cpp.get("floorletPrice"), () -> pricer.floorletPrice(0.03));
        check.error(name + "/floorletRate", cpp.get("floorletRate"), () -> pricer.floorletRate(0.03));
    }

    @Test
    public void optionletsOfCouponPricers() {
        optionlets("averaging multiple resets", new AveragingMultipleResetsPricer());
        optionlets("compounding multiple resets", new CompoundingMultipleResetsPricer());
        final SmileSection smile = new FlatSmileSection(1.0, 0.2, new Actual365Fixed(), 0.03);
        optionlets("range accrual", new RangeAccrualPricerByBgm(0.5, smile, smile, false, false));
        check.assertNoDifference();
    }

    @Test
    public void indexesOfDailyTenors() {
        final JSONObject cpp = expected("daily tenors");
        final Period tenor = new Period(3, TimeUnit.Days);
        check.error("euribor", cpp.get("euribor"), () -> new Euribor(tenor));
        check.error("euribor365", cpp.get("euribor365"), () -> new Euribor365(tenor));
        check.error("eurlibor", cpp.get("eurlibor"), () -> new EURLibor(tenor));
        check.error("usdlibor", cpp.get("usdlibor"), () -> new USDLibor(tenor));
        check.error("bibor", cpp.get("bibor"), () -> new Bibor(tenor));
        check.error("bkbm", cpp.get("bkbm"), () -> new Bkbm(tenor));
        check.error("bbsw", cpp.get("bbsw"), () -> new Bbsw(tenor));
        check.assertNoDifference();
    }

    private void calculus(final String name, final Interpolation interpolation) {
        final JSONObject cpp = expected(name);
        check.error(name + "/primitive", cpp.get("primitive"), () -> interpolation.primitive(0.03));
        check.error(name + "/derivative", cpp.get("derivative"), () -> interpolation.derivative(0.03));
        check.error(name + "/second", cpp.get("secondDerivative"), () -> interpolation.secondDerivative(0.03));
    }

    @Test
    public void calculusOfSmileInterpolations() {
        final Array x = new Array(new double[] {0.01, 0.02, 0.03, 0.04, 0.05});
        final Array y = new Array(new double[] {0.30, 0.26, 0.24, 0.23, 0.235});
        calculus("sabr", new SABRInterpolation(x, y, 1.0, 0.03, 0.04, 0.5, 0.4, 0.1, true, true, true, true));
        calculus("no-arbitrage sabr",
                new NoArbSabrInterpolation(x, y, 1.0, 0.03, 0.04, 0.5, 0.4, 0.1, true, true, true, true));
        calculus("svi",
                new SviInterpolation(x, y, 1.0, 0.03, 0.04, 0.1, 0.1, 0.1, 0.0, true, true, true, true, true));
        calculus("zabr", new ZabrInterpolation(x, y, 1.0, 0.03, 0.04, 0.5, 0.4, 0.1, 1.0, true, true, true, true, true,
                true, null, null));
        check.assertNoDifference();
    }

    @Test
    public void arguments() {
        final JSONObject cpp = expected("arguments");
        check.error("drezner, low", cpp.get("correlation of drezner, low"),
                () -> new BivariateCumulativeNormalDistributionDr78(-1.5));
        check.error("drezner, high", cpp.get("correlation of drezner, high"),
                () -> new BivariateCumulativeNormalDistributionDr78(1.5));
        check.error("west, low", cpp.get("correlation of west, low"),
                () -> new BivariateCumulativeNormalDistributionWe04DP(-1.5));
        check.error("west, high", cpp.get("correlation of west, high"),
                () -> new BivariateCumulativeNormalDistributionWe04DP(1.5));
        check.error("variance curve", cpp.get("variance curve, same date twice"),
                () -> new BlackVarianceCurve(TODAY, new Date[] {TODAY.add(30), TODAY.add(30)},
                        new double[] {0.2, 0.21}, new Actual365Fixed()));
        final SmileSection smile = new FlatSmileSection(1.0, 0.2, new Actual365Fixed(), 0.03);
        check.error("negative moneyness", cpp.get("negative moneyness"),
                () -> new SmileSectionUtils(smile, new double[] {-0.5, 0.5, 1.0}, 0.03, false));
        check.error("moneyness out of order", cpp.get("moneyness out of order"),
                () -> new SmileSectionUtils(smile, new double[] {0.0, 1.0, 0.5}, 0.03, false));
        check.same("five parameters", cpp.get("sabr section with five parameters"), () -> {
            new SabrSmileSection(1.0, 0.03, new double[] {0.04, 0.5, 0.4, 0.1, 7.0});
            return "accepted";
        });
        check.assertNoDifference();
    }

    private void section(final String name, final SabrSmileSection section) {
        final JSONObject cpp = expected("sabr sections").getJSONObject(name);
        check.value(name + "/time", cpp.get("time"), section::exerciseTime);
        check.value(name + "/volatility", cpp.get("volatility"), () -> section.volatility(0.035));
        check.value(name + "/variance", cpp.get("variance"), () -> section.variance(0.035));
    }

    @Test
    public void sabrSectionsWithDefaultArguments() {
        final double[] sabr = {0.04, 0.5, 0.4, 0.1};
        final Date expiry = TODAY.add(400);
        final Date reference = TODAY.sub(100);
        section("date", new SabrSmileSection(expiry, 0.03, sabr));
        section("reference date", new SabrSmileSection(expiry, 0.03, sabr, reference));
        section("day counter", new SabrSmileSection(expiry, 0.03, sabr, reference,
                new Actual365Fixed(Actual365Fixed.Convention.NoLeap)));
        section("shift", new SabrSmileSection(expiry, 0.03, sabr, reference, new Actual365Fixed(), 0.01));
        section("time and shift", new SabrSmileSection(1.5, 0.03, sabr, 0.01));
        check.assertNoDifference();
    }
}
