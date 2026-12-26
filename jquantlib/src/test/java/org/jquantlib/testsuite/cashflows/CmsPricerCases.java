/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.
 */
package org.jquantlib.testsuite.cashflows;

import static org.jquantlib.testsuite.util.Tolerance.assertTight;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.function.BiFunction;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.CmsCoupon;
import org.jquantlib.cashflow.CmsCouponPricer;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.indexes.EuriborSwapIsdaFixA;
import org.jquantlib.indexes.SwapIndex;
import org.jquantlib.model.VolatilityType;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.SwaptionVolatilityStructure;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.volatilities.swaption.ConstantSwaptionVolatility;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.testsuite.util.ReferenceReader;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.json.JSONArray;
import org.json.JSONObject;

/** Prices the CMS coupons of {@code migration-harness/cpp/probes/cashflows/cms_pricers_probe.cpp}. */
final class CmsPricerCases {

    private static final Date TODAY = new Date(28, Month.January, 2010);
    private static final Calendar CALENDAR = new Target();

    private CmsPricerCases() {
    }

    /**
     * Checks every case whose pricer's name starts with {@code prefix}.
     *
     * @param normalTolerance relative tolerance of the caplets and floorlets with a normal volatility
     * @param pricers makes the pricer of a case, given the rest of the pricer's name
     */
    static void check(final String prefix, final double normalTolerance,
            final BiFunction<String, Market, CmsCouponPricer> pricers) {
        new Settings().setEvaluationDate(TODAY);
        final Handle<YieldTermStructure> curve =
                new Handle<YieldTermStructure>(new FlatForward(TODAY, 0.04, new Actual360()));
        final ReferenceReader reference = ReferenceReader.load("cashflows/cms_pricers");
        int cases = 0;
        for (final String name : reference.caseNames()) {
            final JSONObject in = reference.getCase(name).inputs();
            final String pricerName = in.getString("pricer");
            if (!pricerName.startsWith(prefix)) {
                continue;
            }
            cases++;
            final Handle<Quote> reversion = new Handle<Quote>(new SimpleQuote(in.getDouble("reversion")));
            final CmsCouponPricer pricer = pricers.apply(pricerName.substring(prefix.length()),
                    new Market(volatility(in.getString("volatility")), reversion));
            pricer.initialize(coupon(in, curve));

            final JSONObject cpp = (JSONObject) reference.getCase(name).expectedRaw();
            final double tolerance = "normal".equals(in.getString("volatility")) ? normalTolerance : 1e-12;
            check(name + ", swaplet price", cpp.getDouble("swaplet_price"), pricer.swapletPrice(), 1e-12);
            check(name + ", swaplet rate", cpp.getDouble("swaplet_rate"), pricer.swapletRate(), 1e-12);
            check(name + ", caplet rate", cpp.getDouble("caplet_rate"), pricer.capletRate(0.042), 1e-12);
            check(name + ", floorlet rate", cpp.getDouble("floorlet_rate"), pricer.floorletRate(0.042), 1e-12);
            final JSONArray strikes = in.getJSONArray("strikes");
            for (int i = 0; i < strikes.length(); i++) {
                final double strike = strikes.getDouble(i);
                if (!cpp.getJSONArray("caplets").isNull(i)) {
                    check(name + ", caplet at " + strike, cpp.getJSONArray("caplets").getDouble(i),
                            pricer.capletPrice(strike), tolerance);
                    check(name + ", floorlet at " + strike, cpp.getJSONArray("floorlets").getDouble(i),
                            pricer.floorletPrice(strike), tolerance);
                }
            }
        }
        assertTrue(cases > 0);
    }

    private static CmsCoupon coupon(final JSONObject in, final Handle<YieldTermStructure> curve) {
        final SwapIndex index = new EuriborSwapIsdaFixA(new Period(in.getInt("tenor_years"), TimeUnit.Years), curve);
        final Date start = CALENDAR.advance(TODAY, new Period(in.getInt("start_months"), TimeUnit.Months));
        final Date end = CALENDAR.advance(start, new Period(in.getInt("months"), TimeUnit.Months));
        final CmsCoupon coupon = new CmsCoupon(end, 100000.0, start, end, 2, index, in.getDouble("gearing"),
                in.getDouble("spread"), new Date(), new Date(), new Actual360(), false);
        if (coupon.fixingDate().lt(TODAY)) {
            index.addFixing(coupon.fixingDate(), 0.043, true);
        }
        return coupon;
    }

    private static Handle<SwaptionVolatilityStructure> volatility(final String name) {
        return new Handle<SwaptionVolatilityStructure>(switch (name) {
            case "lognormal" -> volatility(0.20, VolatilityType.ShiftedLognormal, 0.0);
            case "normal" -> volatility(0.008, VolatilityType.Normal, 0.0);
            default -> volatility(0.12, VolatilityType.ShiftedLognormal, 0.03);
        });
    }

    private static SwaptionVolatilityStructure volatility(final double value, final VolatilityType type,
            final double shift) {
        return new ConstantSwaptionVolatility(TODAY, CALENDAR, BusinessDayConvention.ModifiedFollowing,
                new Handle<Quote>(new SimpleQuote(value)), new Actual365Fixed(), type, shift);
    }

    private static void check(final String what, final double cpp, final double java, final double tolerance) {
        assertTight(what, cpp, java, Math.max(1e-14, tolerance * Math.abs(cpp)));
    }

    /** What every pricer needs. */
    record Market(Handle<SwaptionVolatilityStructure> volatility, Handle<Quote> reversion) {
    }
}
