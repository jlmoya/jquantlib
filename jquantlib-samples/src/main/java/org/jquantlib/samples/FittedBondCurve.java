/*
 Copyright (C) 2007 Allen Kuo
 Copyright (C) 2015 Andres Hernandez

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

import static org.jquantlib.time.BusinessDayConvention.ModifiedFollowing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.StringJoiner;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.daycounters.SimpleDayCounter;
import org.jquantlib.instruments.Bond;
import org.jquantlib.math.interpolations.factories.LogLinear;
import org.jquantlib.math.matrixutilities.Array;
import org.jquantlib.math.optimization.NoConstraint;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.IterativeBootstrap;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.BondHelper;
import org.jquantlib.termstructures.yieldcurves.CubicBSplinesFitting;
import org.jquantlib.termstructures.yieldcurves.Discount;
import org.jquantlib.termstructures.yieldcurves.ExponentialSplinesFitting;
import org.jquantlib.termstructures.yieldcurves.FittedBondDiscountCurve;
import org.jquantlib.termstructures.yieldcurves.FittingMethod;
import org.jquantlib.termstructures.yieldcurves.FixedRateBondHelper;
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.NaturalCubicFitting;
import org.jquantlib.termstructures.yieldcurves.NelsonSiegelFitting;
import org.jquantlib.termstructures.yieldcurves.PiecewiseYieldCurve;
import org.jquantlib.termstructures.yieldcurves.SimplePolynomialFitting;
import org.jquantlib.termstructures.yieldcurves.SpreadFittingMethod;
import org.jquantlib.termstructures.yieldcurves.SvenssonFitting;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.DateGeneration;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.Schedule;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.time.calendars.Target;
import org.jquantlib.util.DataFormatters;

/** Compare par rates from a bootstrapped curve and eight fits as bonds age and their prices change. */
public class FittedBondCurve implements Runnable {

    private static final double[] COUPONS = { 0.0200, 0.0225, 0.0250, 0.0275, 0.0300,
            0.0325, 0.0350, 0.0375, 0.0400, 0.0425, 0.0450, 0.0475, 0.0500, 0.0525, 0.0550 };
    private final Date start;
    private final Calendar calendar = new Target();
    private final DayCounter dc = new SimpleDayCounter();

    public static void main(final String[] args) {
        new FittedBondCurve().run();
    }

    public FittedBondCurve() {
        this(Date.todaysDate());
    }

    FittedBondCurve(final Date date) {
        start = calendar.adjust(date.clone());
    }

    private BondHelper[] bonds(final Date settlement, final SimpleQuote[] prices) {
        final BondHelper[] helpers = new BondHelper[prices.length];
        for (int i = 0; i < prices.length; ++i) {
            final Date maturity = calendar.advance(settlement, 2 * (i + 1), TimeUnit.Years);
            final Schedule schedule = new Schedule(settlement, maturity, new Period(Frequency.Annual), calendar,
                    ModifiedFollowing, ModifiedFollowing, DateGeneration.Rule.Backward, false);
            helpers[i] = new FixedRateBondHelper(new Handle<>(prices[i]), 0, 100, schedule,
                    new double[] { COUPONS[i] }, dc, ModifiedFollowing, 100);
        }
        return helpers;
    }

    private FittingMethod[] methods() {
        final double[] knots = { -30, -20, 0, 5, 10, 15, 20, 25, 30, 40, 50 };
        final Handle<YieldTermStructure> discount = new Handle<>(new FlatForward(0, calendar, 0.01, dc));
        return new FittingMethod[] {
            new ExponentialSplinesFitting(true),
            new SimplePolynomialFitting(3, true),
            new NelsonSiegelFitting(),
            new CubicBSplinesFitting(knots, true),
            new SvenssonFitting(),
            new SpreadFittingMethod(new NelsonSiegelFitting(), discount),
            new ExponentialSplinesFitting(true, 7, 0.02, new Array(0), new NoConstraint()),
            new NaturalCubicFitting(new double[] { 5, 10, 15, 20, 25 })
        };
    }

    private double parRate(final YieldTermStructure curve, final List<Date> dates) {
        QL.require(dates.size() >= 2, "at least two dates are required");
        double sum = 0.0;
        for (int i = 1; i < dates.size(); ++i) {
            final double dt = dc.yearFraction(dates.get(i - 1), dates.get(i));
            QL.require(dt >= 0.0, "unsorted dates");
            sum += curve.discount(dates.get(i)) * dt;
        }
        return (curve.discount(dates.get(0)) - curve.discount(dates.get(dates.size() - 1))) / sum;
    }

    private static String column(final double value) {
        return "%6s".formatted(DataFormatters.fixed(value, 3));
    }

    private final class Curves {
        private final BondHelper[] helpers;
        private final YieldTermStructure bootstrap;
        private final FittedBondDiscountCurve[] fitted;

        Curves(final BondHelper[] helpers, final BondHelper[] bootstrapHelpers, final FittingMethod[] methods) {
            this.helpers = helpers;
            bootstrap = new PiecewiseYieldCurve<>(Discount.class, LogLinear.class, IterativeBootstrap.class,
                    0, calendar, bootstrapHelpers, dc);
            fitted = new FittedBondDiscountCurve[methods.length];
            for (int i = 0; i < methods.length; ++i) {
                fitted[i] = new FittedBondDiscountCurve(0, calendar, helpers, dc, methods[i], 1.0e-10, 5000);
            }
        }

        void printFits(final String fixedKappa) {
            final String[] names = { "exponential splines", "simple polynomial", "Nelson-Siegel", "cubic B-splines",
                    "Svensson", "Nelson-Siegel spread", fixedKappa, "natural cubic splines" };
            for (int i = 0; i < fitted.length; ++i) {
                System.out.println("(" + (char) ('a' + i) + ") " + names[i]);
                System.out.println("reference date : " + fitted[i].referenceDate());
                System.out.println("number of iterations : " + fitted[i].fitResults().numberOfIterations());
                System.out.println();
            }
        }

        void printRates(final Date today) {
            final StringJoiner header = new StringJoiner(" | ");
            header.add(" tenor").add("coupon").add("bstrap");
            for (int i = 0; i < fitted.length; ++i) {
                header.add("   (" + (char) ('a' + i) + ")");
            }
            System.out.println(header);
            final Date settlement = calendar.advance(today, 0, TimeUnit.Days);
            for (int i = 0; i < helpers.length; ++i) {
                final var flows = helpers[i].bond().cashflows();
                final List<Date> dates = new ArrayList<>();
                dates.add(settlement);
                // Only coupons contribute to the annuity. The last flow is the redemption.
                for (int j = 0; j < flows.size() - 1; ++j) {
                    if (!flows.get(j).hasOccurred(settlement, false)) {
                        dates.add(flows.get(j).date());
                    }
                }
                final StringJoiner row = new StringJoiner(" | ");
                row.add(column(dc.yearFraction(today, flows.get(flows.size() - 1).date())));
                row.add(column(100 * COUPONS[COUPONS.length - helpers.length + i]));
                row.add(column(100 * parRate(bootstrap, dates)));
                for (final var curve : fitted) {
                    row.add(column(100 * parRate(curve, dates)));
                }
                System.out.println(row);
            }
        }
    }

    private static void paragraph(final String... lines) {
        System.out.println("\n\n");
        for (final String line : lines) {
            System.out.println(line);
        }
        System.out.println();
    }

    @Override
    public void run() {
        final Settings settings = new Settings();
        settings.setEvaluationDate(start.clone());
        final Date settlement = calendar.advance(start, 0, TimeUnit.Days);
        System.out.println();
        System.out.println("Today's date: " + start);
        System.out.println("Bonds' settlement date: " + settlement);
        System.out.println("Calculating fit for " + COUPONS.length + " bonds.....");
        System.out.println();

        final SimpleQuote[] prices = new SimpleQuote[COUPONS.length];
        Arrays.setAll(prices, i -> new SimpleQuote(100));
        // Bootstrapping needs its own helpers, linked to its curve but observing the same quotes.
        final BondHelper[] helpers = bonds(settlement, prices);
        final BondHelper[] bootstrap = bonds(settlement, prices);
        final FittingMethod[] methods = methods();
        final Curves all = new Curves(helpers, bootstrap, methods);
        all.printFits("exponential splines, fixed kappa");
        System.out.println("Output par rates for each curve. In this case, ");
        System.out.println("par rates should equal coupons for these par bonds.");
        System.out.println();
        all.printRates(start);

        paragraph("Now add 23 months to today. Par rates should be ",
                "automatically recalculated because today's date ",
                "changes.  Par rates will NOT equal coupons (YTM ",
                "will, with the correct compounding), but the ",
                "piecewise yield curve par rates can be used as ",
                "a benchmark for correct par rates.");
        final Date later = calendar.advance(start, 23, TimeUnit.Months, ModifiedFollowing);
        settings.setEvaluationDate(later);
        all.printFits("exponential spline, fixed kappa");
        System.out.println("\n");
        all.printRates(later);

        paragraph("Now add one more month, for a total of two years ",
                "from the original date. The first instrument is ",
                "now expired and par rates should again equal ",
                "coupon values, since clean prices did not change.");
        final Date today = calendar.advance(start, 24, TimeUnit.Months, ModifiedFollowing);
        settings.setEvaluationDate(today);
        final Curves remaining = new Curves(Arrays.copyOfRange(helpers, 1, helpers.length),
                Arrays.copyOfRange(bootstrap, 1, bootstrap.length), methods);
        remaining.printFits("exponential, fixed kappa");
        remaining.printRates(today);

        paragraph("Now decrease prices by a small amount, corresponding",
                "to a theoretical five basis point parallel + shift of",
                "the yield curve. Because bond quotes change, the new ",
                "par rates should be recalculated automatically.");
        for (int i = 1; i < prices.length; ++i) {
            final Bond bond = helpers[i].bond();
            final double price = prices[i].value();
            final double yield = BondFunctions.yield(bond, new Bond.Price(price, Bond.Price.Type.Clean), dc,
                    Compounding.Compounded, Frequency.Annual, today);
            final double duration = BondFunctions.duration(bond, yield, dc, Compounding.Compounded, Frequency.Annual,
                    CashFlows.Duration.Modified, today);
            prices[i].setValue(price - duration * price * (5.0 / 10000));
        }
        remaining.printRates(today);
    }
}
