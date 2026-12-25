/*
 Copyright (C) 2026 Jose Moya

 This source code is released under the BSD License.
 JQuantLib is based on QuantLib. http://quantlib.org/
 */
package org.jquantlib.testsuite.pricingengines.credit;

import java.util.Arrays;

import org.jquantlib.Settings;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.instruments.Claim;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.Protection;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.ForwardFlat;
import org.jquantlib.math.interpolations.factories.Linear;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.credit.IntegralCdsEngine;
import org.jquantlib.pricingengines.credit.IsdaCdsEngine;
import org.jquantlib.pricingengines.credit.MidPointCdsEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.AbstractTermStructure;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.credit.InterpolatedDefaultDensityCurve;
import org.jquantlib.termstructures.credit.InterpolatedHazardRateCurve;
import org.jquantlib.termstructures.credit.InterpolatedSurvivalProbabilityCurve;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ForwardRate;
import org.jquantlib.termstructures.yieldcurves.InterpolatedDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedForwardCurve;
import org.jquantlib.termstructures.yieldcurves.InterpolatedZeroCurve;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.ZeroYield;
import org.jquantlib.testsuite.util.CppCase;
import org.jquantlib.testsuite.util.CppComparison;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.WeekendsOnly;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;

/**
 * The three engines of {@link CreditDefaultSwap} against C++. References:
 * {@code migration-harness/cpp/probes/python/pe_cdsengines.cpp} and {@code pe_isdacds.cpp}.
 */
public class CdsEnginesReferenceTest {

    private static final Date TODAY = new Date(46190);
    private static final double[] DISCOUNTS = {1.0, 0.996, 0.985, 0.955, 0.9, 0.81, 0.62};
    private static final double[] FORWARDS = {0.02, 0.025, 0.03, 0.028, 0.035, 0.04, 0.045};
    private static final double[] SURVIVAL = {1.0, 0.998, 0.99, 0.97, 0.92, 0.83, 0.65};
    private static final double[] HAZARD = {0.01, 0.012, 0.015, 0.02, 0.022, 0.03, 0.035};

    private final CppComparison comparison = new CppComparison();

    @Before
    public void setEvaluationDate() {
        new Settings().setEvaluationDate(TODAY.clone());
    }

    @Test
    public void midPointAndIntegral() {
        final Handle<YieldTermStructure> discount = new Handle<>(yieldCurve("discount", TODAY));
        final Handle<DefaultProbabilityTermStructure> credit = new Handle<>(creditCurve("hazard", TODAY));
        for (final CppCase c : CppCase.of("python/pe_cdsengines", comparison)) {
            final JSONObject in = c.cpp();
            final Claim decaying = new Claim() {
                @Override
                public double amount(final Date d, final double notional, final double recovery) {
                    return notional * (1.0 - recovery - 0.0001 * d.sub(TODAY));
                }
            };
            compare(c, swap(c, new Date(48019), new Actual360(),
                    new Actual360(true), in.getString("claim").equals("decaying") ? decaying : null),
                    in.getString("engine").equals("midpoint")
                            ? new MidPointCdsEngine(credit, 0.4, discount, includeSettlement(in))
                            : new IntegralCdsEngine(
                                    new Period(in.getInt("step_length"), TimeUnit.values()[in.getInt("step_unit")]),
                                    credit, 0.4, discount, includeSettlement(in)));
        }
        comparison.verify();
    }

    @Test
    public void isda() {
        for (final CppCase c : CppCase.of("python/pe_isdacds", comparison)) {
            final JSONObject in = c.cpp();
            final Claim half = new Claim() {
                @Override
                public double amount(final Date d, final double notional, final double recovery) {
                    return 0.5 * notional * (1.0 - recovery);
                }
            };
            final DayCounter dc = dayCounter(in.getString("day_counter"));
            final Date curveDate = c.date("curve_date");
            compare(c, swap(c, c.date("end"), dc, dc, in.getString("claim").equals("half") ? half : null),
                    new IsdaCdsEngine(new Handle<>(creditCurve(in.getString("credit"), curveDate)), 0.4,
                            new Handle<>(yieldCurve(in.getString("yield"), curveDate)), includeSettlement(in),
                            IsdaCdsEngine.NumericalFix.values()[in.getInt("numerical_fix")],
                            IsdaCdsEngine.AccrualBias.values()[in.getInt("accrual_bias")],
                            IsdaCdsEngine.ForwardsInCouponPeriod.values()[in.getInt("forwards_in_coupon_period")]));
        }
        comparison.verify();
    }

    private static CreditDefaultSwap swap(final CppCase c, final Date end, final DayCounter dayCounter,
            final DayCounter lastPeriodDayCounter, final Claim claim) {
        final JSONObject in = c.cpp();
        final Schedule schedule = new Schedule(c.date("start"), end, new Period(3, TimeUnit.Months),
                new WeekendsOnly(), BusinessDayConvention.Following, BusinessDayConvention.Unadjusted,
                DateGeneration.Rule.CDS, false);
        final Protection.Side side = in.getInt("side") == 0 ? Protection.Side.Buyer : Protection.Side.Seller;
        final boolean settlesAccrual = in.getBoolean("settles_accrual");
        final boolean paysAtDefaultTime = in.getBoolean("pays_at_default_time");
        return in.getBoolean("has_upfront")
                ? new CreditDefaultSwap(side, 10000000.0, 0.03, 0.01, schedule, BusinessDayConvention.Following,
                        dayCounter, settlesAccrual, paysAtDefaultTime, c.date("protection_start"),
                        c.date("upfront_date"), claim, lastPeriodDayCounter, true, new Date(), 3)
                : new CreditDefaultSwap(side, 10000000.0, 0.01, schedule, BusinessDayConvention.Following,
                        dayCounter, settlesAccrual, paysAtDefaultTime, c.date("protection_start"), claim,
                        lastPeriodDayCounter, true, new Date(), 3);
    }

    private static Boolean includeSettlement(final JSONObject in) {
        return in.isNull("include_settlement") ? null : (Boolean) in.getBoolean("include_settlement");
    }

    private void compare(final CppCase c, final CreditDefaultSwap cds, final PricingEngine engine) {
        cds.setPricingEngine(engine);
        try {
            cds.NPV();
        } catch (final LibraryException e) {
            // a Date prints as "June 17, 2026" here and as "June 17th, 2026" in C++
            comparison.same(c.name() + ": message", e.getMessage(),
                    c.cpp().optString("message").replaceAll("(\\d)(st|nd|rd|th),", "$1,"));
            return;
        }
        c.same("raises", false);
        if (c.cpp().getBoolean("raises")) {
            return;
        }
        c.tight("npv", cds::NPV);
        c.tight("fair_spread", cds::fairSpread);
        c.tight("fair_upfront", cds::fairUpfront);
        c.tight("coupon_leg_bps", cds::couponLegBPS);
        c.tight("coupon_leg_npv", cds::couponLegNPV);
        c.tight("default_leg_npv", cds::defaultLegNPV);
        c.tight("upfront_npv", cds::upfrontNPV);
        c.tight("upfront_bps", cds::upfrontBPS);
        c.tight("accrual_rebate_npv", cds::accrualRebateNPV);
    }

    private static DayCounter dayCounter(final String name) {
        switch (name) {
        case "act360":
            return new Actual360();
        case "act360inc":
            return new Actual360(true);
        case "act365":
            return new Actual365Fixed();
        case "thirty360":
            return new Thirty360(Thirty360.Convention.BondBasis);
        default:
            throw new AssertionError(name);
        }
    }

    private static Date[] nodes(final Date d, final int... days) {
        return Arrays.stream(days).mapToObj(d::add).toArray(Date[]::new);
    }

    private static Date[] nodes(final Date d) {
        return nodes(d, 0, 60, 200, 500, 1100, 2000, 4000);
    }

    /** Ends before the swap matures. */
    private static Date[] shortNodes(final Date d) {
        return nodes(d, 0, 200, 700, 1100);
    }

    private static YieldTermStructure yieldCurve(final String name, final Date d) {
        final DayCounter dc = new Actual365Fixed();
        switch (name) {
        case "flat":
            return new FlatForward(d, 0.03, dc);
        case "flat_zero":
            return new FlatForward(d, 0.0, dc);
        case "flat_act360":
            return new FlatForward(d, 0.03, new Actual360());
        case "discount":
            return new InterpolatedDiscountCurve<>(LogLinear.class, nodes(d), DISCOUNTS, dc);
        case "discount_short":
            return extrapolated(new InterpolatedDiscountCurve<>(LogLinear.class, shortNodes(d),
                    Arrays.copyOf(DISCOUNTS, 4), dc));
        case "discount_linear":
            return new InterpolatedDiscountCurve<>(Linear.class, nodes(d), DISCOUNTS, dc);
        case "forward_backward_flat":
            return new InterpolatedForwardCurve<>(BackwardFlat.class, nodes(d), FORWARDS, dc);
        case "forward_forward_flat":
            return new InterpolatedForwardCurve<>(ForwardFlat.class, nodes(d), FORWARDS, dc);
        case "forward_linear":
            return new InterpolatedForwardCurve<>(Linear.class, nodes(d), FORWARDS, dc);
        case "zero_linear":
            return new InterpolatedZeroCurve<>(Linear.class, nodes(d), FORWARDS, dc);
        case "piecewise_discount":
            return new PiecewiseYieldCurve<>(Discount.class, LogLinear.class, IterativeBootstrap.class, d,
                    deposits(), dc);
        case "piecewise_forward":
            return new PiecewiseYieldCurve<>(ForwardRate.class, BackwardFlat.class, IterativeBootstrap.class, d,
                    deposits(), dc);
        case "piecewise_zero":
            return new PiecewiseYieldCurve<>(ZeroYield.class, Linear.class, IterativeBootstrap.class, d,
                    deposits(), dc);
        default:
            throw new AssertionError(name);
        }
    }

    private static RateHelper[] deposits() {
        final int[] years = {1, 2, 4, 7};
        final double[] quotes = {0.030, 0.034, 0.036, 0.041};
        final RateHelper[] helpers = new RateHelper[years.length];
        Arrays.setAll(helpers, i -> new DepositRateHelper(quotes[i], new Period(years[i], TimeUnit.Years), 0,
                new WeekendsOnly(), BusinessDayConvention.Following, false, new Actual365Fixed()));
        return helpers;
    }

    private static DefaultProbabilityTermStructure creditCurve(final String name, final Date d) {
        final DayCounter dc = new Actual365Fixed();
        switch (name) {
        case "flat":
            return new FlatHazardRate(d, 0.02, dc);
        case "flat_tiny":
            return new FlatHazardRate(d, 1.0e-5, dc);
        case "flat_act360":
            return new FlatHazardRate(d, 0.02, new Actual360());
        case "survival":
            return new InterpolatedSurvivalProbabilityCurve<>(LogLinear.class, nodes(d), SURVIVAL, dc);
        case "survival_linear":
            return new InterpolatedSurvivalProbabilityCurve<>(Linear.class, nodes(d), SURVIVAL, dc);
        case "hazard":
            return new InterpolatedHazardRateCurve<>(BackwardFlat.class, nodes(d), HAZARD, dc);
        case "hazard_short":
            return extrapolated(new InterpolatedHazardRateCurve<>(BackwardFlat.class, shortNodes(d),
                    Arrays.copyOf(HAZARD, 4), dc));
        case "hazard_linear":
            return new InterpolatedHazardRateCurve<>(Linear.class, nodes(d), HAZARD, dc);
        case "density":
            return new InterpolatedDefaultDensityCurve<>(Linear.class, nodes(d), HAZARD, dc);
        default:
            throw new AssertionError(name);
        }
    }

    private static <C extends AbstractTermStructure> C extrapolated(final C curve) {
        curve.enableExtrapolation();
        return curve;
    }
}
