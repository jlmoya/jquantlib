/*
 Copyright (C) 2008 Jose Aparicio
 Copyright (C) 2014 Peter Caspers

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
*/

package org.jquantlib.samples;

import static org.jquantlib.time.BusinessDayConvention.Following;
import static org.jquantlib.time.BusinessDayConvention.ModifiedFollowing;
import static org.jquantlib.time.BusinessDayConvention.Unadjusted;
import static org.jquantlib.time.TimeUnit.Months;
import static org.jquantlib.time.TimeUnit.Years;
import static org.jquantlib.util.DataFormatters.number;
import static org.jquantlib.util.DataFormatters.rate;

import java.util.ArrayList;
import java.util.List;

import org.jquantlib.Settings;
import org.jquantlib.cashflow.FixedRateCoupon;
import org.jquantlib.currencies.Europe;
import org.jquantlib.daycounters.Actual360;
import org.jquantlib.daycounters.Actual365Fixed;
import org.jquantlib.daycounters.Thirty360;
import org.jquantlib.indexes.Euribor6M;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.instruments.CreditDefaultSwap;
import org.jquantlib.instruments.Protection;
import org.jquantlib.math.interpolations.factories.BackwardFlat;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.transcendental.JQuantMath;
import org.jquantlib.pricingengines.credit.IsdaCdsEngine;
import org.jquantlib.pricingengines.credit.MidPointCdsEngine;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.DefaultProbabilityTermStructure;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.RateHelper;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.credit.DefaultProbabilityHelper;
import org.jquantlib.termstructures.credit.FlatHazardRate;
import org.jquantlib.termstructures.credit.PiecewiseDefaultCurve;
import org.jquantlib.termstructures.credit.SpreadCdsHelper;
import org.jquantlib.termstructures.yieldcurves.DepositRateHelper;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SwapRateHelper;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.MakeSchedule;
import org.jquantlib.time.Month;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.time.calendars.WeekendsOnly;

/** Hazard rates from credit default swaps and two examples of the ISDA model. */
public class CDS implements Runnable {

    public static void main(final String[] args) {
        new CDS().run(args.length == 1 ? Integer.parseInt(args[0]) : 0);
    }

    @Override
    public void run() {
        run(0);
    }

    private void run(final int selection) {
        final Runnable[] examples = { CDS::flatSpreads, CDS::referenceTrade, CDS::isdaCurves };
        final Settings settings = new Settings();
        final boolean indexed = settings.isUseIndexedCoupon();
        try {
            for (int i = 0; i < examples.length; ++i) {
                if (selection == 0 || selection == i + 1) {
                    System.out.println("***** Running example #" + (i + 1) + " *****");
                    examples[i].run();
                }
            }
        } finally {
            settings.setUseIndexedCoupon(indexed);
        }
    }

    private static void flatSpreads() {
        System.out.println();
        final Calendar calendar = new Target();
        final Date today = calendar.adjust(new Date(15, Month.May, 2007));
        new Settings().setEvaluationDate(today);
        final Actual365Fixed dc = new Actual365Fixed();
        final Handle<YieldTermStructure> discount = new Handle<>(new FlatForward(today, 0.01, dc));
        final Date settlement = calendar.advance(today, 1, TimeUnit.Days);
        final double spread = 0.015, recovery = 0.5;
        final Period[] tenors = { new Period(3, Months), new Period(6, Months), new Period(1, Years), new Period(2, Years) };
        final List<DefaultProbabilityHelper> helpers = new ArrayList<>();
        for (final Period tenor : tenors) {
            helpers.add(new SpreadCdsHelper(spread, tenor, 1, calendar, Frequency.Quarterly, Following,
                    DateGeneration.Rule.TwentiethIMM, dc, recovery, discount));
        }
        final var hazard = new PiecewiseDefaultCurve<>(PiecewiseDefaultCurve.Flavor.HAZARD_RATE,
                BackwardFlat.class, today, helpers, dc);
        System.out.println("Calibrated hazard rate values: ");
        for (final var node : hazard.nodes()) {
            System.out.println("hazard rate on " + node.first() + " is " + number(node.second()));
        }
        System.out.println();
        System.out.println("Some survival probability values: ");
        // Guide to Exotic Credit Derivatives, p. 32, assumes a flat 3% hazard rate.
        final double[] expected = { 0.9704, 0.9418 };
        for (int years = 1; years <= 2; ++years) {
            final double survival = hazard.survivalProbability(today.add(new Period(years, Years)));
            System.out.println(years + "Y survival probability: " + rate(survival));
            System.out.println("               expected: " + rate(expected[years - 1]));
        }
        System.out.println();
        System.out.println();
        System.out.println("Repricing of quoted CDSs employed for calibration: ");
        final var engine = new MidPointCdsEngine(new Handle<>(hazard), recovery, discount);
        for (final Period tenor : tenors) {
            final Schedule schedule = new MakeSchedule().from(settlement).to(calendar.adjust(settlement.add(tenor), Following))
                    .withFrequency(Frequency.Quarterly).withCalendar(calendar).withTerminationDateConvention(Unadjusted)
                    .withRule(DateGeneration.Rule.TwentiethIMM).schedule();
            final var swap = new CreditDefaultSwap(Protection.Side.Seller, 1_000_000, spread, schedule, Following, dc);
            swap.setPricingEngine(engine);
            System.out.println(tenor + " fair spread: " + rate(swap.fairSpread()));
            System.out.println("   NPV:         " + number(swap.NPV()));
            System.out.println("   default leg: " + number(swap.defaultLegNPV()));
            System.out.println("   coupon leg:  " + number(swap.couponLegNPV()));
            System.out.println();
        }
        System.out.println();
        System.out.println();
    }

    private static RateHelper[] instruments(final Calendar calendar, final IborIndex index, final double[] deposits,
            final int[] years, final double[] swaps) {
        final int[] months = { 1, 2, 3, 6, 9, 12 };
        final RateHelper[] helpers = new RateHelper[deposits.length + swaps.length];
        for (int i = 0; i < deposits.length; ++i) {
            helpers[i] = new DepositRateHelper(deposits[i], new Period(months[i], Months), 2, calendar,
                    ModifiedFollowing, false, new Actual360());
        }
        for (int i = 0; i < swaps.length; ++i) {
            helpers[i + deposits.length] = new SwapRateHelper(swaps[i], new Period(years[i], Years), calendar,
                    Frequency.Annual, ModifiedFollowing, new Thirty360(Thirty360.Convention.BondBasis), index);
        }
        return helpers;
    }

    private static YieldTermStructure yieldCurve(final RateHelper[] helpers) {
        final var curve = new PiecewiseYieldCurve<>(Discount.class, LogLinear.class, IterativeBootstrap.class,
                0, new WeekendsOnly(), helpers, new Actual365Fixed());
        curve.enableExtrapolation();
        return curve;
    }

    private static SpreadCdsHelper isdaHelper(final double spread, final Period tenor, final YieldTermStructure discount) {
        return new SpreadCdsHelper(spread, tenor, 1, new WeekendsOnly(), Frequency.Quarterly, Following,
                DateGeneration.Rule.CDS, new Actual360(), 0.4, new Handle<>(discount), true, true,
                new Date(), new Actual360(true), true, CreditDefaultSwap.PricingModel.ISDA);
    }

    private static DefaultProbabilityTermStructure creditCurve(final List<DefaultProbabilityHelper> helpers) {
        return new PiecewiseDefaultCurve<>(PiecewiseDefaultCurve.Flavor.SURVIVAL_PROBABILITY,
                LogLinear.class, 0, new WeekendsOnly(), helpers, new Actual365Fixed());
    }

    private static String zeroRate(final YieldTermStructure curve, final Date date) {
        return number(curve.zeroRate(date, new Actual365Fixed(), Compounding.Continuous).rate());
    }

    private static void referenceTrade() {
        final Date today = new Date(25, Month.September, 2014);
        new Settings().setEvaluationDate(today);
        final Calendar calendar = new WeekendsOnly();
        final Schedule dates = new MakeSchedule().from(today).to(new Target().adjust(today.add(new Period(2, Years)), Following))
                .withFrequency(Frequency.Quarterly).withCalendar(calendar).withConvention(ModifiedFollowing)
                .withTerminationDateConvention(ModifiedFollowing).withRule(DateGeneration.Rule.CDS).schedule();
        dates.dates().forEach(System.out::println);

        new Settings().setEvaluationDate(new Date(21, Month.October, 2014));
        new Settings().setUseIndexedCoupon(false);
        final RateHelper[] helpers = instruments(new Target(), new Euribor6M(),
                new double[] { 0.000060, 0.000450, 0.000810, 0.001840, 0.002560, 0.003370 },
                new int[] { 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 15, 20, 30 },
                new double[] { 0.002230, 0.002760, 0.003530, 0.004520, 0.005720, 0.007050, 0.008420,
                        0.009720, 0.010900, 0.012870, 0.014970, 0.017000, 0.018210 });
        final YieldTermStructure curve = yieldCurve(helpers);
        System.out.println("ISDA rate curve: ");
        for (final RateHelper helper : helpers) {
            final Date d = helper.latestDate();
            System.out.println(d + "\t" + zeroRate(curve, d) + "\t" + number(curve.discount(d)));
        }

        final Schedule schedule = new Schedule(new Date(22, Month.September, 2014), new Date(20, Month.December, 2019),
                new Period(3, Months), calendar, Following, Unadjusted, DateGeneration.Rule.CDS, false);
        final var trade = new CreditDefaultSwap(Protection.Side.Buyer, 100_000_000, 0.01, schedule, Following,
                new Actual360(), true, true, new Date(22, Month.October, 2014), null, new Actual360(true), true);
        final var coupon = (FixedRateCoupon) trade.coupons().get(0);
        System.out.println("first period = " + coupon.accrualStartDate() + " to " + coupon.accrualEndDate()
                + " accrued amount = " + number(coupon.accruedAmount(new Date(24, Month.October, 2014))));
        final var flat = new FlatHazardRate(0, calendar, 0.016739207493630, new Actual365Fixed());
        trade.setPricingEngine(new IsdaCdsEngine(new Handle<>(flat), 0.4, new Handle<>(curve), false,
                IsdaCdsEngine.NumericalFix.Taylor, IsdaCdsEngine.AccrualBias.NoBias,
                IsdaCdsEngine.ForwardsInCouponPeriod.Piecewise));
        System.out.println("reference trade NPV = " + number(trade.NPV()));

        final var helper = isdaHelper(0.00672658551, new Period(54, Months), curve);
        final var credit = creditCurve(List.of(helper));
        System.out.println("ISDA credit curve: ");
        final Date d = helper.latestDate();
        final double pd = credit.defaultProbability(d);
        System.out.println(d + ";" + number(pd) + ";" + number(1 - pd) + ";"
                + number(-JQuantMath.log(1 - pd) / credit.timeFromReference(d)));
    }

    // Appendix E of OpenGamma's The Pricing and Risk Management of Credit Default Swaps.
    private static void isdaCurves() {
        new Settings().setEvaluationDate(new Date(13, Month.June, 2011));
        new Settings().setUseIndexedCoupon(false);
        final Calendar calendar = new WeekendsOnly();
        final IborIndex index = new IborIndex("IsdaIbor", new Period(6, Months), 2, new Europe.EURCurrency(),
                calendar, ModifiedFollowing, false, new Actual360());
        final RateHelper[] helpers = instruments(calendar, index,
                new double[] { 0.00445, 0.00949, 0.01234, 0.01776, 0.01935, 0.02084 },
                new int[] { 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 15, 20, 25, 30 },
                new double[] { 0.01652, 0.02018, 0.02303, 0.02525, 0.02696, 0.02825, 0.02931,
                        0.03017, 0.03092, 0.03160, 0.03231, 0.03367, 0.03419, 0.03411, 0.03412 });
        final YieldTermStructure curve = yieldCurve(helpers);
        final int[] months = { 6, 12, 36, 60, 84, 120 };
        final double[] spreads = { 0.007927, 0.007927, 0.012239, 0.016979, 0.019271, 0.020860 };
        final List<DefaultProbabilityHelper> contracts = new ArrayList<>();
        for (int i = 0; i < months.length; ++i) {
            contracts.add(isdaHelper(spreads[i], new Period(months[i], Months), curve));
        }
        final var credit = creditCurve(contracts);
        System.out.println("ISDA yield curve:");
        System.out.println("date;time;zeroyield");
        for (final RateHelper helper : helpers) {
            final Date d = helper.latestDate();
            System.out.println(d + ";" + number(curve.timeFromReference(d)) + ";" + zeroRate(curve, d));
        }
        System.out.println("ISDA credit curve:");
        System.out.println("date;time;survivalprob");
        for (final var helper : contracts) {
            final Date d = helper.latestDate();
            System.out.println(d + ";" + number(credit.timeFromReference(d)) + ";" + number(credit.survivalProbability(d)));
        }
    }
}
