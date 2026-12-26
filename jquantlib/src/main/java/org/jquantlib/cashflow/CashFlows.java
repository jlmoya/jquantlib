/*
 Copyright (C) 2009 Ueli Hofstetter
 Copyright (C) 2009 Richard Gomes

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <jquant-devel@lists.sourceforge.net>. The license is also available online at
 <http://www.jquantlib.org/index.php/LICENSE.TXT>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

package org.jquantlib.cashflow;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Ops;
import org.jquantlib.math.distributions.Derivative;
import org.jquantlib.math.solvers1D.Brent;
import org.jquantlib.math.solvers1D.NewtonSafe;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.quotes.SimpleQuote;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.termstructures.yieldcurves.ZeroSpreadedTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;

import java.util.ArrayList;
import java.util.List;

/**
 * Cashflow-analysis functions
 *
 * @author Ueli Hofstetter
 * @author Richard Gomes
 */

public class CashFlows {

    private static final double basisPoint_ = 1.0e-4;
    /**
     * Singleton instance for the whole application.
     * <p>
     * In an application server environment, it could be by class loader depending on scope of the JQuantLib library to
     * the module.
     *
     * @see <a href="http://www.cs.umd.edu/~pugh/java/memoryModel/DoubleCheckedLocking.html">The "Double-Checked Locking
     * is Broken" Declaration </a>
     */
    private static volatile CashFlows instance = null;

    //
    // private constructors
    //

    private CashFlows() {
        // cannot be directly instantiated
    }

    //
    // public static methods
    //

    public static CashFlows getInstance() {
        if ( instance == null ) {
            synchronized ( CashFlows.class ) {
                if ( instance == null ) {
                    instance = new CashFlows();
                }
            }
        }
        return instance;
    }

    //
    // Coupon-pricer leg helpers
    //
    // Mirror C++ free functions in ql/cashflows/couponpricer.{hpp,cpp}:
    //
    //   void setCouponPricer(const Leg&, const ext::shared_ptr<FloatingRateCouponPricer>&);
    //   void setCouponPricers(const Leg&, const std::vector<ext::shared_ptr<FloatingRateCouponPricer> >&);
    //
    // JQL keeps the visitor implementation in PricerSetter; these statics
    // are thin facades so callers can use the C++-style API surface.
    //

    /**
     * Apply {@code pricer} to every coupon in {@code leg}.
     * <p>
     * Mirrors C++ {@code QuantLib::setCouponPricer(const Leg&, const ext::shared_ptr<FloatingRateCouponPricer>&)}.
     */
    public static void setCouponPricer(final Leg leg, final FloatingRateCouponPricer pricer) {
        PricerSetter.setCouponPricer(leg, pricer);
    }

    /**
     * Apply pricers element-wise to {@code leg}; the last pricer is re-used for any trailing coupons when
     * {@code pricers.size() < leg.size()}.
     * <p>
     * Mirrors C++ {@code QuantLib::setCouponPricers(const Leg&, const std::vector<...> &)} in
     * ql/cashflows/couponpricer.cpp lines 468-484.
     */
    public static void setCouponPricers(final Leg leg, final java.util.List< FloatingRateCouponPricer > pricers) {
        PricerSetter.setCouponPricers(leg, pricers);
    }

    /**
     * Gives each cash flow the first of the pricers that it takes.
     * <p>
     * Mirrors the overloads of C++ {@code QuantLib::setCouponPricers} with two, three and four pricers.
     */
    public static void setCouponPricers(final Leg leg, final FloatingRateCouponPricer p1,
            final FloatingRateCouponPricer p2, final FloatingRateCouponPricer... others) {
        PricerSetter.setCouponPricers(leg, p1, p2, others);
    }

    //
    // public methods
    //

    /**
     * NPV of the cash flows: the sum of the flows still to come, each discounted according to the given curve. Mirrors
     * C++ {@code CashFlows::npv(leg, discountCurve, includeSettlementDateFlows, settlementDate, npvDate)}.
     *
     * @param includeSettlementDateFlows whether a flow on the settlement date is still pending (true) or already paid
     *                                   (false); if null, the settings decide
     * @param settlementDate             the settlement date; if null, the evaluation date is used
     * @param npvDate                    the date the NPV is discounted to; if null, defaults to {@code settlementDate}
     */
    public static double npv(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows, Date settlementDate, Date npvDate) {
        if ( leg.isEmpty() ) {
            return 0.0;
        }
        settlementDate = orEvaluationDate(settlementDate);
        npvDate = isNull(npvDate) ? settlementDate : npvDate;

        double totalNPV = 0.0;
        for ( final CashFlow cf : leg ) {
            if ( !cf.hasOccurred(settlementDate, includeSettlementDateFlows)
                    && !cf.tradingExCoupon(settlementDate) ) {
                totalNPV += cf.amount() * discountCurve.discount(cf.date());
            }
        }
        return totalNPV / discountCurve.discount(npvDate);
    }

    public static double npv(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows) {
        return npv(leg, discountCurve, includeSettlementDateFlows, new Date());
    }

    public static double npv(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows, final Date settlementDate) {
        return npv(leg, discountCurve, includeSettlementDateFlows, settlementDate, new Date());
    }

    public static double npv(final Leg leg, final YieldTermStructure discountCurve) {
        return npv(leg, discountCurve, null, null, null);
    }

    private static boolean isNull(final Date date) {
        return date == null || date.isNull();
    }

    private static Date orEvaluationDate(final Date date) {
        return isNull(date) ? new Settings().evaluationDate() : date;
    }

    /**
     * NPV and BPS of the cash flows, computed together.
     * <p>
     * C++ parity: {@code CashFlows::npvbps} (cashflows.cpp). Upstream computes
     * both in a single pass "for performance reason" and returns a
     * {@code std::pair<Real,Real>}; Java returns a two-element array
     * {@code {npv, bps}} to avoid introducing a tuple type here.
     * <p>
     * New in v1.43 usage: required by
     * {@code DiscountingConstNotionalCrossCurrencySwapEngine}.
     *
     * @param leg the cash-flow sequence
     * @param discountCurve the discounting term structure
     * @param includeSettlementDateFlows whether flows on the settlement date count
     * @param settlementDate settlement date; null//null-date defaults to the evaluation date
     * @param npvDate date to which the result is discounted; null/null-date defaults to settlementDate
     * @return {@code {npv, bps}}
     */
    public static double[] npvbps(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) {
        double npv = 0.0;
        double bps = 0.0;
        if ( leg == null || leg.isEmpty() ) {
            return new double[] { npv, bps };
        }

        Date settlement = settlementDate;
        if ( settlement == null || settlement.isNull() ) {
            settlement = new Settings().evaluationDate();
        }
        Date npvDt = npvDate;
        if ( npvDt == null || npvDt.isNull() ) {
            npvDt = settlement;
        }

        for ( int i = 0; i < leg.size(); ++i ) {
            final CashFlow cf = leg.get(i);
            if ( !cf.hasOccurred(settlement, includeSettlementDateFlows) && !cf.tradingExCoupon(settlement) ) {
                final double df = discountCurve.discount(cf.date());
                npv += cf.amount() * df;
                if ( cf instanceof Coupon ) {
                    final Coupon cp = (Coupon) cf;
                    bps += cp.nominal() * cp.accrualPeriod() * df;
                }
            }
        }

        final double d = discountCurve.discount(npvDt);
        npv /= d;
        bps = basisPoint_ * bps / d;
        return new double[] { npv, bps };
    }

    public static double[] npvbps(final Leg leg, final YieldTermStructure discountCurve) {
        return npvbps(leg, discountCurve, null);
    }

    public static double[] npvbps(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows) {
        return npvbps(leg, discountCurve, includeSettlementDateFlows, new Date());
    }

    public static double[] npvbps(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows, final Date settlementDate) {
        return npvbps(leg, discountCurve, includeSettlementDateFlows, settlementDate, new Date());
    }

    /**
     * Stepwise time-to-discount for one cashflow. Mirrors C++ {@code getStepwiseDiscountTime} (cashflows.cpp:568-600).
     * For a {@link Coupon} we accumulate using the coupon's reference period; for any other cashflow, fall back to
     * {@code dc.yearFraction(lastDate, cashFlowDate)}.
     */
    private static double stepwiseDiscountTime(final CashFlow cashFlow, final DayCounter dc, final Date npvDate,
            final Date lastDate) {
        final Date cashFlowDate = cashFlow.date();
        Date refStartDate;
        Date refEndDate;
        final Coupon coupon = (cashFlow instanceof Coupon) ? (Coupon) cashFlow : null;
        if ( coupon != null ) {
            refStartDate = coupon.referencePeriodStart();
            refEndDate = coupon.referencePeriodEnd();
        } else {
            if ( lastDate.equals(npvDate) ) {
                // No previous coupon date — fake a year before.
                refStartDate = cashFlowDate.sub(new Period(1, TimeUnit.Years));
            } else {
                refStartDate = lastDate;
            }
            refEndDate = cashFlowDate;
        }

        if ( coupon != null && !lastDate.equals(coupon.accrualStartDate()) ) {
            final double couponPeriod = dc.yearFraction(coupon.accrualStartDate(), cashFlowDate, refStartDate,
                    refEndDate);
            final double accruedPeriod = dc.yearFraction(coupon.accrualStartDate(), lastDate, refStartDate, refEndDate);
            return couponPeriod - accruedPeriod;
        }
        return dc.yearFraction(lastDate, cashFlowDate, refStartDate, refEndDate);
    }

    /**
     * The yield for each of the periods which end with a cash flow. It is compounded for the two mixed conventions,
     * except in one period: the first one for SimpleThenCompounded, the one of the last flow of the leg for
     * CompoundedThenSimple. Mirrors C++ {@code stepwiseYields} and {@code choose} (v1.44.1 cashflows.cpp:595-629).
     */
    private static final class StepwiseYield {

        private final Leg leg;
        private final Compounding compounding;
        private final InterestRate main;
        private final InterestRate exception;
        private boolean inFirstPeriod = true;

        StepwiseYield(final Leg leg, final InterestRate y) {
            this.leg = leg;
            this.compounding = y.compounding();
            final boolean mixed = compounding == Compounding.SimpleThenCompounded
                    || compounding == Compounding.CompoundedThenSimple;
            this.main = mixed ? withCompounding(y, Compounding.Compounded) : y;
            this.exception = mixed ? withCompounding(y, Compounding.Simple) : y;
        }

        private static InterestRate withCompounding(final InterestRate y, final Compounding compounding) {
            return new InterestRate(y.rate(), y.dayCounter(), compounding, y.frequency());
        }

        /** The yield for the period which ends with the next flow that has not occurred. */
        InterestRate next(final CashFlow cf) {
            final boolean first = inFirstPeriod;
            inFirstPeriod = false;
            if ( compounding == Compounding.SimpleThenCompounded ) {
                return first ? exception : main;
            }
            if ( compounding == Compounding.CompoundedThenSimple ) {
                return cf.date().equals(leg.last().date()) ? exception : main;
            }
            return main;
        }
    }

    /**
     * NPV of the cash flows, discounted from one flow to the next with a constant yield. A flow that trades ex-coupon
     * at the settlement date adds nothing, but its date still ends a discounting period. Mirrors C++
     * {@code CashFlows::npv(leg, InterestRate, includeSettlementDateFlows, settlementDate, npvDate)}.
     *
     * @param leg                        the cash-flow leg
     * @param y                          the constant-yield interest rate
     * @param includeSettlementDateFlows whether a flow on the settlement date is still pending (true) or already paid
     *                                   (false); if null, the settings decide
     * @param settlementDate             the settlement date; if null, the evaluation date is used
     * @param npvDate                    the date the NPV is discounted to; if null, defaults to {@code settlementDate}
     */
    public static double npv(final Leg leg, final InterestRate y, final Boolean includeSettlementDateFlows,
            Date settlementDate, Date npvDate) {
        if ( leg.isEmpty() ) {
            return 0.0;
        }
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        if ( npvDate == null || npvDate.isNull() ) {
            npvDate = settlementDate;
        }

        double npv = 0.0;
        double discount = 1.0;
        Date lastDate = npvDate;
        final DayCounter dc = y.dayCounter();
        final StepwiseYield yields = new StepwiseYield(leg, y);
        for ( final CashFlow cf : leg ) {
            if ( cf.hasOccurred(settlementDate, includeSettlementDateFlows) ) {
                continue;
            }
            final double amount = amount(cf, settlementDate);
            final InterestRate stepYield = yields.next(cf);
            discount *= stepYield.discountFactor(stepwiseDiscountTime(cf, dc, npvDate, lastDate));
            npv += amount * discount;
            lastDate = cf.date();
        }
        return npv;
    }

    public static double npv(final Leg leg, final InterestRate y) {
        return npv(leg, y, null);
    }

    public static double npv(final Leg leg, final InterestRate y, final Boolean includeSettlementDateFlows) {
        return npv(leg, y, includeSettlementDateFlows, new Date());
    }

    public static double npv(final Leg leg, final InterestRate y, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return npv(leg, y, includeSettlementDateFlows, settlementDate, new Date());
    }

    public static double npv(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return npv(leg, new InterestRate(yield, dayCounter, compounding, frequency), includeSettlementDateFlows,
                settlementDate, npvDate);
    }

    public static double npv(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return npv(leg, yield, dayCounter, compounding, frequency, null);
    }

    public static double npv(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows) {
        return npv(leg, yield, dayCounter, compounding, frequency, includeSettlementDateFlows, new Date());
    }

    public static double npv(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return npv(leg, yield, dayCounter, compounding, frequency, includeSettlementDateFlows, settlementDate,
                new Date());
    }

    /** The amount of a flow, zero if it trades ex-coupon at the settlement date. */
    private static double amount(final CashFlow cf, final Date settlementDate) {
        final double amount = cf.amount();
        return cf.tradingExCoupon(settlementDate) ? 0.0 : amount;
    }

    /**
     * Basis-point sensitivity of the cash flows: the change in NPV when the rate paid by the coupons changes by one
     * basis point. Mirrors C++
     * {@code CashFlows::bps(leg, discountCurve, includeSettlementDateFlows, settlementDate, npvDate)}.
     */
    public static double bps(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows, Date settlementDate, Date npvDate) {
        if ( leg.isEmpty() ) {
            return 0.0;
        }
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        if ( npvDate == null || npvDate.isNull() ) {
            npvDate = settlementDate;
        }

        double bps = 0.0;
        for ( final CashFlow cf : leg ) {
            if ( cf instanceof final Coupon c && !c.hasOccurred(settlementDate, includeSettlementDateFlows)
                    && !c.tradingExCoupon(settlementDate) ) {
                bps += c.nominal() * c.accrualPeriod() * discountCurve.discount(c.date());
            }
        }
        return basisPoint_ * bps / discountCurve.discount(npvDate);
    }

    public static double bps(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows) {
        return bps(leg, discountCurve, includeSettlementDateFlows, new Date());
    }

    public static double bps(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows, final Date settlementDate) {
        return bps(leg, discountCurve, includeSettlementDateFlows, settlementDate, new Date());
    }

    public static double bps(final Leg leg, final YieldTermStructure discountCurve) {
        return bps(leg, discountCurve, null, null, null);
    }

    /**
     * At-the-money rate of the cash flows: the fixed rate for which a fixed-rate leg, equivalent to the given one, has
     * the required NPV. Mirrors C++
     * {@code CashFlows::atmRate(leg, discountCurve, includeSettlementDateFlows, settlementDate, npvDate, npv)}.
     *
     * @param targetNpv the required NPV; if null, the NPV of the given leg is used
     */
    public static double atmRate(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows, Date settlementDate, Date npvDate, final Double targetNpv) {
        if ( leg.isEmpty() ) {
            return 0.0;
        }
        settlementDate = orEvaluationDate(settlementDate);
        npvDate = isNull(npvDate) ? settlementDate : npvDate;

        double npv = 0.0;
        double bps = 0.0;
        double nonSensNPV = 0.0;
        for ( final CashFlow cf : leg ) {
            if ( !cf.hasOccurred(settlementDate, includeSettlementDateFlows)
                    && !cf.tradingExCoupon(settlementDate) ) {
                final double discount = discountCurve.discount(cf.date());
                npv += cf.amount() * discount;
                if ( cf instanceof final Coupon c ) {
                    bps += c.nominal() * c.accrualPeriod() * discount;
                } else {
                    nonSensNPV += cf.amount() * discount;
                }
            }
        }

        final double target = (targetNpv == null ? npv : targetNpv * discountCurve.discount(npvDate)) - nonSensNPV;
        if ( target == 0.0 ) {
            return 0.0;
        }
        QL.require(bps != 0.0, "null bps: impossible atm rate");
        return target / bps;
    }

    public static double atmRate(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows, final Date settlementDate) {
        return atmRate(leg, discountCurve, includeSettlementDateFlows, settlementDate, new Date());
    }

    public static double atmRate(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) {
        return atmRate(leg, discountCurve, includeSettlementDateFlows, settlementDate, npvDate, null);
    }

    public static double atmRate(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows) {
        return atmRate(leg, discountCurve, includeSettlementDateFlows, null, null, null);
    }

    public static double atmRate(final Leg leg, final YieldTermStructure discountCurve) {
        return atmRate(leg, discountCurve, null, null, null, null);
    }

    /**
     * Basis-point sensitivity of the cash flows, discounted from one coupon to the next with a constant yield. Mirrors
     * C++ {@code CashFlows::bps(leg, InterestRate, includeSettlementDateFlows, settlementDate, npvDate)}
     * (v1.44.1 cashflows.cpp:926-967).
     */
    public static double bps(final Leg leg, final InterestRate yield, final Boolean includeSettlementDateFlows,
            Date settlementDate, Date npvDate) {
        if ( leg.isEmpty() ) {
            return 0.0;
        }
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        if ( npvDate == null || npvDate.isNull() ) {
            npvDate = settlementDate;
        }

        double bps = 0.0;
        double discount = 1.0;
        Date lastDate = npvDate;
        final DayCounter dc = yield.dayCounter();
        final StepwiseYield yields = new StepwiseYield(leg, yield);
        for ( final CashFlow cf : leg ) {
            // a coupon that trades ex-coupon counts, and a flow that is not a coupon does not end a period
            if ( cf.hasOccurred(settlementDate, includeSettlementDateFlows) || !(cf instanceof final Coupon coupon) ) {
                continue;
            }
            final InterestRate stepYield = yields.next(cf);
            discount *= stepYield.discountFactor(stepwiseDiscountTime(cf, dc, npvDate, lastDate));
            bps += coupon.nominal() * coupon.accrualPeriod() * discount;
            lastDate = cf.date();
        }
        return basisPoint_ * bps;
    }

    public static double bps(final Leg leg, final InterestRate yield) {
        return bps(leg, yield, null);
    }

    public static double bps(final Leg leg, final InterestRate yield, final Boolean includeSettlementDateFlows) {
        return bps(leg, yield, includeSettlementDateFlows, new Date());
    }

    public static double bps(final Leg leg, final InterestRate yield, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return bps(leg, yield, includeSettlementDateFlows, settlementDate, new Date());
    }

    public static double bps(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return bps(leg, new InterestRate(yield, dayCounter, compounding, frequency), includeSettlementDateFlows,
                settlementDate, npvDate);
    }

    public static double bps(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return bps(leg, yield, dayCounter, compounding, frequency, null);
    }

    public static double bps(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows) {
        return bps(leg, yield, dayCounter, compounding, frequency, includeSettlementDateFlows, new Date());
    }

    public static double bps(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return bps(leg, yield, dayCounter, compounding, frequency, includeSettlementDateFlows, settlementDate,
                new Date());
    }

    /**
     * Implied internal rate of return: the rate at which the NPV of the cash flows is the given one. Throws if the
     * signs of the flows do not allow one. Mirrors C++ {@code CashFlows::yield}, solver included.
     */
    public static double yield(final Leg leg, final double npv, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate, final double accuracy, final int maxIterations,
            final double guess) {
        final NewtonSafe solver = new NewtonSafe();
        solver.setMaxEvaluations(maxIterations);
        final IrrFinder objFunction = new IrrFinder(leg, npv, dayCounter, compounding, frequency,
                includeSettlementDateFlows, settlementDate, npvDate);
        return solver.solve(objFunction, accuracy, guess, guess / 10.0);
    }

    public static double yield(final Leg leg, final double npv, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return CashFlows.yield(leg, npv, dayCounter, compounding, frequency, null);
    }

    public static double yield(final Leg leg, final double npv, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows) {
        return CashFlows.yield(leg, npv, dayCounter, compounding, frequency, includeSettlementDateFlows, new Date());
    }

    public static double yield(final Leg leg, final double npv, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return CashFlows.yield(leg, npv, dayCounter, compounding, frequency, includeSettlementDateFlows, settlementDate,
                new Date());
    }

    public static double yield(final Leg leg, final double npv, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate, final double accuracy) {
        return CashFlows.yield(leg, npv, dayCounter, compounding, frequency, includeSettlementDateFlows, settlementDate,
                npvDate, accuracy, 100);
    }

    public static double yield(final Leg leg, final double npv, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate, final double accuracy, final int maxIterations) {
        return CashFlows.yield(leg, npv, dayCounter, compounding, frequency, includeSettlementDateFlows, settlementDate,
                npvDate, accuracy, maxIterations, 0.05);
    }

    public static double yield(final Leg leg, final double npv, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return CashFlows.yield(leg, npv, dayCounter, compounding, frequency, includeSettlementDateFlows,
                settlementDate, npvDate, 1.0e-10, 100, 0.05);
    }

    /** The NPV of a leg for a yield, its derivatives with respect to the yield and its sum of amounts times time. */
    private static final class CashFlowResults {
        double npv;
        double firstDerivative;
        double secondDerivative;
        double weightedTime;
    }

    /**
     * The discount factor of a flow is the product of those of the periods up to it, and the derivatives are those of
     * this product. Mirrors C++ {@code cashFlowResults} (v1.44.1 cashflows.cpp:637-713).
     */
    private static CashFlowResults cashFlowResults(final Leg leg, final InterestRate y,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate,
            final boolean computeFirstDerivative, final boolean computeSecondDerivative) {
        final CashFlowResults results = new CashFlowResults();
        double discount = 1.0;
        double firstDerivative = 0.0;
        double secondDerivative = 0.0;
        double t = 0.0;
        Date lastDate = npvDate;
        final DayCounter dc = y.dayCounter();
        final StepwiseYield yields = new StepwiseYield(leg, y);
        for ( final CashFlow cf : leg ) {
            if ( cf.hasOccurred(settlementDate, includeSettlementDateFlows) ) {
                continue;
            }
            final double amount = amount(cf, settlementDate);
            final double dt = stepwiseDiscountTime(cf, dc, npvDate, lastDate);
            t += dt;

            final double previousDiscount = discount;
            final InterestRate stepYield = yields.next(cf);
            final double thisDiscount = stepYield.discountFactor(dt);
            discount = previousDiscount * thisDiscount;

            if ( computeFirstDerivative ) {
                final double previousFirstDerivative = firstDerivative;
                final double thisFirstDerivative = stepYield.discountFactorFirstDerivative(dt);
                firstDerivative = previousFirstDerivative * thisDiscount + previousDiscount * thisFirstDerivative;
                results.firstDerivative += amount * firstDerivative;
                if ( computeSecondDerivative ) {
                    final double thisSecondDerivative = stepYield.discountFactorSecondDerivative(dt);
                    secondDerivative = secondDerivative * thisDiscount
                            + 2.0 * previousFirstDerivative * thisFirstDerivative
                            + previousDiscount * thisSecondDerivative;
                    results.secondDerivative += amount * secondDerivative;
                }
            }

            results.npv += amount * discount;
            results.weightedTime += t * amount * discount;
            lastDate = cf.date();
        }
        return results;
    }

    /** Mirrors C++ {@code modifiedDuration} (cashflows.cpp). */
    private static double modifiedDuration(final Leg leg, final InterestRate y,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) {
        final CashFlowResults results = cashFlowResults(leg, y, includeSettlementDateFlows, settlementDate, npvDate,
                true, false);
        return results.npv == 0.0 ? 0.0 : -results.firstDerivative / results.npv;
    }

    /** Mirrors C++ {@code simpleDuration} (cashflows.cpp). */
    private static double simpleDuration(final Leg leg, final InterestRate y,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) {
        final CashFlowResults results = cashFlowResults(leg, y, includeSettlementDateFlows, settlementDate, npvDate,
                false, false);
        return results.npv == 0.0 ? 0.0 : results.weightedTime / results.npv;
    }

    /**
     * Cash-flow duration.
     * <p>
     * The simple duration of a string of cash flows is defined as
     * {@latex[ D_ \mathrm{simple} = \frac{\sum t_i c_i B(t_i)}{\sum c_i B(t_i)} } where {@latex$ c_i } is the amount of
     * the {@latex$ i }-th cash flow, {@latex$ t_i } is its payment time, and {@latex$ B(t_i) } is the corresponding
     * discount according to the passed yield.
     * <p>
     * The modified duration is defined as {@latex[ D_ \mathrm{modified} = -\frac{1}{P} \frac{\partial P}{\partial y} }
     * where {@latex$ P }is the present value of the cash flows according to the given IRR {@latex$ y }.
     * <p>
     * The Macaulay duration is defined for a compounded IRR as
     * {@latex[ D_ \mathrm{Macaulay} = \left( 1 + \frac{y}{N} \right) D_{\mathrm{modified}} } where {@latex$ y } is the
     * IRR and {@latex$ N } is the number of cash flows per year.
     */
    public static double duration(final Leg leg, final InterestRate y, final Duration type,
            final Boolean includeSettlementDateFlows, Date settlementDate, Date npvDate) {
        if ( leg.isEmpty() ) {
            return 0.0;
        }
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        if ( npvDate == null || npvDate.isNull() ) {
            npvDate = settlementDate;
        }

        switch ( type ) {
        case Simple:
            return simpleDuration(leg, y, includeSettlementDateFlows, settlementDate, npvDate);
        case Modified:
            return modifiedDuration(leg, y, includeSettlementDateFlows, settlementDate, npvDate);
        case Macaulay:
            QL.require(y.compounding() == Compounding.Compounded, "compounded rate required");
            return (1.0 + y.rate() / y.frequency().toInteger()) * modifiedDuration(leg, y, includeSettlementDateFlows,
                    settlementDate, npvDate);
        default:
            throw new LibraryException("unknown duration type");
        }
    }

    public static double duration(final Leg leg, final InterestRate y, final Duration type) {
        return duration(leg, y, type, null);
    }

    public static double duration(final Leg leg, final InterestRate y, final Duration type,
            final Boolean includeSettlementDateFlows) {
        return duration(leg, y, type, includeSettlementDateFlows, new Date());
    }

    public static double duration(final Leg leg, final InterestRate y, final Duration type,
            final Boolean includeSettlementDateFlows, final Date settlementDate) {
        return duration(leg, y, type, includeSettlementDateFlows, settlementDate, new Date());
    }

    public static double duration(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Duration type,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) {
        return duration(leg, new InterestRate(yield, dayCounter, compounding, frequency), type,
                includeSettlementDateFlows, settlementDate, npvDate);
    }

    public static double duration(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Duration type) {
        return duration(leg, yield, dayCounter, compounding, frequency, type, null);
    }

    public static double duration(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Duration type,
            final Boolean includeSettlementDateFlows) {
        return duration(leg, yield, dayCounter, compounding, frequency, type, includeSettlementDateFlows, new Date());
    }

    public static double duration(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Duration type,
            final Boolean includeSettlementDateFlows, final Date settlementDate) {
        return duration(leg, yield, dayCounter, compounding, frequency, type, includeSettlementDateFlows,
                settlementDate, new Date());
    }

    /**
     * Cash-flow convexity
     * <p>
     * The convexity of a string of cash flows is defined as
     * {@latex[ C = \frac{1}{P} \frac{\partial^2 P}{\partial y^2} } where {@latex$ P } is the present value of the cash
     * flows according to the given IRR {@latex$ y }.
     */
    public static double convexity(final Leg leg, final InterestRate y, final Boolean includeSettlementDateFlows,
            Date settlementDate, Date npvDate) {
        if ( leg.isEmpty() ) {
            return 0.0;
        }
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        if ( npvDate == null || npvDate.isNull() ) {
            npvDate = settlementDate;
        }

        final CashFlowResults results = cashFlowResults(leg, y, includeSettlementDateFlows, settlementDate, npvDate,
                true, true);
        return results.npv == 0.0 ? 0.0 : results.secondDerivative / results.npv;
    }

    public static double convexity(final Leg leg, final InterestRate y) {
        return convexity(leg, y, null);
    }

    public static double convexity(final Leg leg, final InterestRate y, final Boolean includeSettlementDateFlows) {
        return convexity(leg, y, includeSettlementDateFlows, new Date());
    }

    public static double convexity(final Leg leg, final InterestRate y, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return convexity(leg, y, includeSettlementDateFlows, settlementDate, new Date());
    }

    public static double convexity(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return convexity(leg, new InterestRate(yield, dayCounter, compounding, frequency),
                includeSettlementDateFlows, settlementDate, npvDate);
    }

    public static double convexity(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return convexity(leg, yield, dayCounter, compounding, frequency, null);
    }

    public static double convexity(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows) {
        return convexity(leg, yield, dayCounter, compounding, frequency, includeSettlementDateFlows, new Date());
    }

    public static double convexity(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return convexity(leg, yield, dayCounter, compounding, frequency, includeSettlementDateFlows, settlementDate,
                new Date());
    }

    /** Basis-point value, obtained by setting dy = 0.0001 in the 2nd-order Taylor series expansion. */
    public static double basisPointValue(final Leg leg, final InterestRate y,
            final Boolean includeSettlementDateFlows, Date settlementDate, Date npvDate) {
        if ( leg.isEmpty() ) {
            return 0.0;
        }
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        if ( npvDate == null || npvDate.isNull() ) {
            npvDate = settlementDate;
        }

        final double npv = npv(leg, y, includeSettlementDateFlows, settlementDate, npvDate);
        final double modifiedDuration = duration(leg, y, Duration.Modified, includeSettlementDateFlows,
                settlementDate, npvDate);
        final double convexity = convexity(leg, y, includeSettlementDateFlows, settlementDate, npvDate);

        final double shift = 0.0001;
        final double delta = -modifiedDuration * npv * shift;
        final double gamma = convexity * npv * (shift * shift);
        return delta + 0.5 * gamma;
    }

    public static double basisPointValue(final Leg leg, final InterestRate y) {
        return basisPointValue(leg, y, null);
    }

    public static double basisPointValue(final Leg leg, final InterestRate y,
            final Boolean includeSettlementDateFlows) {
        return basisPointValue(leg, y, includeSettlementDateFlows, new Date());
    }

    public static double basisPointValue(final Leg leg, final InterestRate y, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return basisPointValue(leg, y, includeSettlementDateFlows, settlementDate, new Date());
    }

    public static double basisPointValue(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return basisPointValue(leg, new InterestRate(yield, dayCounter, compounding, frequency),
                includeSettlementDateFlows, settlementDate, npvDate);
    }

    public static double basisPointValue(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return basisPointValue(leg, yield, dayCounter, compounding, frequency, null);
    }

    public static double basisPointValue(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows) {
        return basisPointValue(leg, yield, dayCounter, compounding, frequency, includeSettlementDateFlows, new Date());
    }

    public static double basisPointValue(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return basisPointValue(leg, yield, dayCounter, compounding, frequency, includeSettlementDateFlows,
                settlementDate, new Date());
    }

    /**
     * Yield value of a basis point: the derivative of the yield with respect to the price multiplied by 0.01.
     */
    public static double yieldValueBasisPoint(final Leg leg, final InterestRate y,
            final Boolean includeSettlementDateFlows, Date settlementDate, Date npvDate) {
        if ( leg.isEmpty() ) {
            return 0.0;
        }
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        if ( npvDate == null || npvDate.isNull() ) {
            npvDate = settlementDate;
        }

        final double npv = npv(leg, y, includeSettlementDateFlows, settlementDate, npvDate);
        final double modifiedDuration = duration(leg, y, Duration.Modified, includeSettlementDateFlows,
                settlementDate, npvDate);

        final double shift = 0.01;
        return (1.0 / (-npv * modifiedDuration)) * shift;
    }

    public static double yieldValueBasisPoint(final Leg leg, final InterestRate y) {
        return yieldValueBasisPoint(leg, y, null);
    }

    public static double yieldValueBasisPoint(final Leg leg, final InterestRate y,
            final Boolean includeSettlementDateFlows) {
        return yieldValueBasisPoint(leg, y, includeSettlementDateFlows, new Date());
    }

    public static double yieldValueBasisPoint(final Leg leg, final InterestRate y,
            final Boolean includeSettlementDateFlows, final Date settlementDate) {
        return yieldValueBasisPoint(leg, y, includeSettlementDateFlows, settlementDate, new Date());
    }

    public static double yieldValueBasisPoint(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return yieldValueBasisPoint(leg, new InterestRate(yield, dayCounter, compounding, frequency),
                includeSettlementDateFlows, settlementDate, npvDate);
    }

    public static double yieldValueBasisPoint(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return yieldValueBasisPoint(leg, yield, dayCounter, compounding, frequency, null);
    }

    public static double yieldValueBasisPoint(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows) {
        return yieldValueBasisPoint(leg, yield, dayCounter, compounding, frequency, includeSettlementDateFlows,
                new Date());
    }

    public static double yieldValueBasisPoint(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return yieldValueBasisPoint(leg, yield, dayCounter, compounding, frequency, includeSettlementDateFlows,
                settlementDate, new Date());
    }

    //
    // inspectors
    //

    /** Earliest date of the leg: the start of accrual of a coupon, or the payment date of any other flow. */
    public static Date startDate(final Leg leg) {
        QL.require(!leg.isEmpty(), "empty leg");
        Date d = Date.maxDate();
        for ( final CashFlow cf : leg ) {
            d = Date.min(d, cf instanceof final Coupon c ? c.accrualStartDate() : cf.date());
        }
        return d;
    }

    /** Latest date of the leg: the end of accrual of a coupon, or the payment date of any other flow. */
    public static Date maturityDate(final Leg leg) {
        QL.require(!leg.isEmpty(), "empty leg");
        Date d = Date.minDate();
        for ( final CashFlow cf : leg ) {
            d = Date.max(d, cf instanceof final Coupon c ? c.accrualEndDate() : cf.date());
        }
        return d;
    }

    public static boolean isExpired(final Leg leg, final Boolean includeSettlementDateFlows, Date settlementDate) {
        settlementDate = orEvaluationDate(settlementDate);
        for ( int i = leg.size(); i > 0; --i ) {
            if ( !leg.get(i - 1).hasOccurred(settlementDate, includeSettlementDateFlows) ) {
                return false;
            }
        }
        return true;
    }

    public static boolean isExpired(final Leg leg) {
        return isExpired(leg, null);
    }

    public static boolean isExpired(final Leg leg, final Boolean includeSettlementDateFlows) {
        return isExpired(leg, includeSettlementDateFlows, null);
    }

    /** Index of the last flow paid at the settlement date, -1 if there is none. */
    public static int previousCashFlow(final Leg leg, final Boolean includeSettlementDateFlows, Date settlementDate) {
        settlementDate = orEvaluationDate(settlementDate);
        for ( int i = leg.size() - 1; i >= 0; --i ) {
            if ( leg.get(i).hasOccurred(settlementDate, includeSettlementDateFlows) ) {
                return i;
            }
        }
        return -1;
    }

    public static int previousCashFlow(final Leg leg) {
        return previousCashFlow(leg, null);
    }

    public static int previousCashFlow(final Leg leg, final Boolean includeSettlementDateFlows) {
        return previousCashFlow(leg, includeSettlementDateFlows, new Date());
    }

    /** Index of the first flow not paid yet at the settlement date, the size of the leg if there is none. */
    public static int nextCashFlow(final Leg leg, final Boolean includeSettlementDateFlows, Date settlementDate) {
        settlementDate = orEvaluationDate(settlementDate);
        for ( int i = 0; i < leg.size(); ++i ) {
            if ( !leg.get(i).hasOccurred(settlementDate, includeSettlementDateFlows) ) {
                return i;
            }
        }
        return leg.size();
    }

    public static int nextCashFlow(final Leg leg) {
        return nextCashFlow(leg, null);
    }

    public static int nextCashFlow(final Leg leg, final Boolean includeSettlementDateFlows) {
        return nextCashFlow(leg, includeSettlementDateFlows, new Date());
    }

    /** The flows paid on the date of the last flow already paid, latest first. */
    private static List<CashFlow> previousCashFlows(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final int last = previousCashFlow(leg, includeSettlementDateFlows, settlementDate);
        final List<CashFlow> flows = new ArrayList<>();
        for ( int i = last; i >= 0 && leg.get(i).date().equals(leg.get(last).date()); --i ) {
            flows.add(leg.get(i));
        }
        return flows;
    }

    /** The flows paid on the date of the next flow. */
    private static List<CashFlow> nextCashFlows(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final int first = nextCashFlow(leg, includeSettlementDateFlows, settlementDate);
        final List<CashFlow> flows = new ArrayList<>();
        for ( int i = first; i < leg.size() && leg.get(i).date().equals(leg.get(first).date()); ++i ) {
            flows.add(leg.get(i));
        }
        return flows;
    }

    /** The first coupon paid on the date of the next flow, null if there is none. */
    private static Coupon nextCoupon(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        for ( final CashFlow cf : nextCashFlows(leg, includeSettlementDateFlows, settlementDate) ) {
            if ( cf instanceof final Coupon c ) {
                return c;
            }
        }
        return null;
    }

    private static double totalAmount(final List<CashFlow> flows) {
        double result = 0.0;
        for ( final CashFlow cf : flows ) {
            result += cf.amount();
        }
        return result;
    }

    private static double aggregateRate(final List<CashFlow> flows) {
        if ( flows.isEmpty() ) {
            return 0.0;
        }
        final Date paymentDate = flows.get(0).date();
        Coupon first = null;
        double result = 0.0;
        for ( final CashFlow cf : flows ) {
            if ( cf instanceof final Coupon c ) {
                if ( first == null ) {
                    first = c;
                } else {
                    QL.require(first.nominal() == c.nominal() && first.accrualPeriod() == c.accrualPeriod()
                            && first.dayCounter().equals(c.dayCounter()),
                            "cannot aggregate two different coupons on " + paymentDate);
                }
                result += c.rate();
            }
        }
        QL.ensure(first != null, "no coupon paid at cashflow date " + paymentDate);
        return result;
    }

    /** Date of the last flow already paid, the null date if there is none. */
    public static Date previousCashFlowDate(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final int i = previousCashFlow(leg, includeSettlementDateFlows, settlementDate);
        return i < 0 ? new Date() : leg.get(i).date();
    }

    public static Date previousCashFlowDate(final Leg leg) {
        return previousCashFlowDate(leg, null);
    }

    public static Date previousCashFlowDate(final Leg leg, final Boolean includeSettlementDateFlows) {
        return previousCashFlowDate(leg, includeSettlementDateFlows, null);
    }

    /** Date of the next flow, the null date if there is none. */
    public static Date nextCashFlowDate(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final int i = nextCashFlow(leg, includeSettlementDateFlows, settlementDate);
        return i == leg.size() ? new Date() : leg.get(i).date();
    }

    public static Date nextCashFlowDate(final Leg leg) {
        return nextCashFlowDate(leg, null);
    }

    public static Date nextCashFlowDate(final Leg leg, final Boolean includeSettlementDateFlows) {
        return nextCashFlowDate(leg, includeSettlementDateFlows, null);
    }

    public static double previousCashFlowAmount(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return totalAmount(previousCashFlows(leg, includeSettlementDateFlows, settlementDate));
    }

    public static double previousCashFlowAmount(final Leg leg) {
        return previousCashFlowAmount(leg, null);
    }

    public static double previousCashFlowAmount(final Leg leg, final Boolean includeSettlementDateFlows) {
        return previousCashFlowAmount(leg, includeSettlementDateFlows, null);
    }

    public static double nextCashFlowAmount(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return totalAmount(nextCashFlows(leg, includeSettlementDateFlows, settlementDate));
    }

    public static double nextCashFlowAmount(final Leg leg) {
        return nextCashFlowAmount(leg, null);
    }

    public static double nextCashFlowAmount(final Leg leg, final Boolean includeSettlementDateFlows) {
        return nextCashFlowAmount(leg, includeSettlementDateFlows, null);
    }

    /** Rate of the coupons paid last; throws if several coupons were paid that differ in more than their rate. */
    public static double previousCouponRate(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return aggregateRate(previousCashFlows(leg, includeSettlementDateFlows, settlementDate));
    }

    public static double previousCouponRate(final Leg leg) {
        return previousCouponRate(leg, null);
    }

    public static double previousCouponRate(final Leg leg, final Boolean includeSettlementDateFlows) {
        return previousCouponRate(leg, includeSettlementDateFlows, null);
    }

    /** Rate of the coupons paid next; throws if several coupons are paid that differ in more than their rate. */
    public static double nextCouponRate(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return aggregateRate(nextCashFlows(leg, includeSettlementDateFlows, settlementDate));
    }

    public static double nextCouponRate(final Leg leg) {
        return nextCouponRate(leg, null);
    }

    public static double nextCouponRate(final Leg leg, final Boolean includeSettlementDateFlows) {
        return nextCouponRate(leg, includeSettlementDateFlows, null);
    }

    public static double nominal(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final Coupon c = nextCoupon(leg, includeSettlementDateFlows, settlementDate);
        return c == null ? 0.0 : c.nominal();
    }

    public static double nominal(final Leg leg) {
        return nominal(leg, null);
    }

    public static double nominal(final Leg leg, final Boolean includeSettlementDateFlows) {
        return nominal(leg, includeSettlementDateFlows, null);
    }

    public static Date accrualStartDate(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final Coupon c = nextCoupon(leg, includeSettlementDateFlows, settlementDate);
        return c == null ? new Date() : c.accrualStartDate();
    }

    public static Date accrualStartDate(final Leg leg) {
        return accrualStartDate(leg, null);
    }

    public static Date accrualStartDate(final Leg leg, final Boolean includeSettlementDateFlows) {
        return accrualStartDate(leg, includeSettlementDateFlows, null);
    }

    public static Date accrualEndDate(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final Coupon c = nextCoupon(leg, includeSettlementDateFlows, settlementDate);
        return c == null ? new Date() : c.accrualEndDate();
    }

    public static Date accrualEndDate(final Leg leg) {
        return accrualEndDate(leg, null);
    }

    public static Date accrualEndDate(final Leg leg, final Boolean includeSettlementDateFlows) {
        return accrualEndDate(leg, includeSettlementDateFlows, null);
    }

    public static Date referencePeriodStart(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final Coupon c = nextCoupon(leg, includeSettlementDateFlows, settlementDate);
        return c == null ? new Date() : c.referencePeriodStart();
    }

    public static Date referencePeriodStart(final Leg leg) {
        return referencePeriodStart(leg, null);
    }

    public static Date referencePeriodStart(final Leg leg, final Boolean includeSettlementDateFlows) {
        return referencePeriodStart(leg, includeSettlementDateFlows, null);
    }

    public static Date referencePeriodEnd(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final Coupon c = nextCoupon(leg, includeSettlementDateFlows, settlementDate);
        return c == null ? new Date() : c.referencePeriodEnd();
    }

    public static Date referencePeriodEnd(final Leg leg) {
        return referencePeriodEnd(leg, null);
    }

    public static Date referencePeriodEnd(final Leg leg, final Boolean includeSettlementDateFlows) {
        return referencePeriodEnd(leg, includeSettlementDateFlows, null);
    }

    public static double accrualPeriod(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final Coupon c = nextCoupon(leg, includeSettlementDateFlows, settlementDate);
        return c == null ? 0.0 : c.accrualPeriod();
    }

    public static double accrualPeriod(final Leg leg) {
        return accrualPeriod(leg, null);
    }

    public static double accrualPeriod(final Leg leg, final Boolean includeSettlementDateFlows) {
        return accrualPeriod(leg, includeSettlementDateFlows, null);
    }

    public static long accrualDays(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final Coupon c = nextCoupon(leg, includeSettlementDateFlows, settlementDate);
        return c == null ? 0 : c.accrualDays();
    }

    public static long accrualDays(final Leg leg) {
        return accrualDays(leg, null);
    }

    public static long accrualDays(final Leg leg, final Boolean includeSettlementDateFlows) {
        return accrualDays(leg, includeSettlementDateFlows, null);
    }

    public static double accruedPeriod(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final Coupon c = nextCoupon(leg, includeSettlementDateFlows, settlementDate);
        return c == null ? 0.0 : c.accruedPeriod(orEvaluationDate(settlementDate));
    }

    public static double accruedPeriod(final Leg leg) {
        return accruedPeriod(leg, null);
    }

    public static double accruedPeriod(final Leg leg, final Boolean includeSettlementDateFlows) {
        return accruedPeriod(leg, includeSettlementDateFlows, null);
    }

    public static long accruedDays(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final Coupon c = nextCoupon(leg, includeSettlementDateFlows, settlementDate);
        return c == null ? 0 : c.accruedDays(orEvaluationDate(settlementDate));
    }

    public static long accruedDays(final Leg leg) {
        return accruedDays(leg, null);
    }

    public static long accruedDays(final Leg leg, final Boolean includeSettlementDateFlows) {
        return accruedDays(leg, includeSettlementDateFlows, null);
    }

    public static double accruedAmount(final Leg leg, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        final Date date = orEvaluationDate(settlementDate);
        double result = 0.0;
        for ( final CashFlow cf : nextCashFlows(leg, includeSettlementDateFlows, date) ) {
            if ( cf instanceof final Coupon c ) {
                result += c.accruedAmount(date);
            }
        }
        return result;
    }

    public static double accruedAmount(final Leg leg) {
        return accruedAmount(leg, null);
    }

    public static double accruedAmount(final Leg leg, final Boolean includeSettlementDateFlows) {
        return accruedAmount(leg, includeSettlementDateFlows, null);
    }

    /**
     * NPV of the cash flows under a Z-spread on the discount curve. Mirrors C++
     * {@code CashFlows::npv(leg, discountCurve, zSpread, comp, freq, includeSettlementDateFlows, settlementDate,
     * npvDate)} (cashflows.cpp:1144-1173). The spread is added on top of the curve's zero rate under the given
     * {@code (compounding, frequency)} pair.
     *
     * <p>Phase 5e.5b-CFC-d-98.
     */
    public static double npv(final Leg leg, final YieldTermStructure discountCurve, final double zSpread,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            Date settlementDate, Date npvDate) {
        if ( leg.isEmpty() ) {
            return 0.0;
        }
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        if ( npvDate == null || npvDate.isNull() ) {
            npvDate = settlementDate;
        }
        final Handle< YieldTermStructure > discountCurveHandle = new Handle< YieldTermStructure >(discountCurve);
        final Handle< Quote > zSpreadQuoteHandle = new Handle< Quote >(new SimpleQuote(zSpread));
        final ZeroSpreadedTermStructure spreadedCurve = new ZeroSpreadedTermStructure(discountCurveHandle,
                zSpreadQuoteHandle, compounding, frequency);
        return npv(leg, spreadedCurve, includeSettlementDateFlows, settlementDate, npvDate);
    }

    public static double npv(final Leg leg, final YieldTermStructure discountCurve, final double zSpread,
            final Compounding compounding, final Frequency frequency) {
        return npv(leg, discountCurve, zSpread, compounding, frequency, null);
    }

    public static double npv(final Leg leg, final YieldTermStructure discountCurve, final double zSpread,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows) {
        return npv(leg, discountCurve, zSpread, compounding, frequency, includeSettlementDateFlows, new Date());
    }

    public static double npv(final Leg leg, final YieldTermStructure discountCurve, final double zSpread,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return npv(leg, discountCurve, zSpread, compounding, frequency, includeSettlementDateFlows, settlementDate,
                new Date());
    }

    /**
     * Implied Z-spread. Mirrors C++
     * {@code CashFlows::zSpread(leg, npv, discount, compounding, frequency, includeSettlementDateFlows, settlementDate,
     * npvDate, accuracy, maxIterations, guess)} (cashflows.cpp:1188-1223): root-finds the spread such that the
     * z-spread-discounted NPV matches the target {@code npv}, using {@link Brent} with the canonical defaults
     * {@code (accuracy=1e-10, maxIterations=100, guess=0.0, step=0.01)}.
     *
     * <p>Phase 5e.5b-CFC-d-98.
     */
    public static double zSpread(final Leg leg, final double npv, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            Date settlementDate, Date npvDate, final double accuracy, final int maxIterations, final double guess) {
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        if ( npvDate == null || npvDate.isNull() ) {
            npvDate = settlementDate;
        }
        final SimpleQuote zSpreadQuote = new SimpleQuote(0.0);
        final Handle< YieldTermStructure > discountHandle = new Handle< YieldTermStructure >(discount);
        final Handle< Quote > zSpreadHandle = new Handle< Quote >(zSpreadQuote);
        final ZeroSpreadedTermStructure spreadedCurve = new ZeroSpreadedTermStructure(discountHandle, zSpreadHandle,
                compounding, frequency);
        final Date sd = settlementDate;
        final Date nd = npvDate;
        final Ops.DoubleOp objFunction = new Ops.DoubleOp() {
            @Override
            public double op(final double s) {
                zSpreadQuote.setValue(s);
                final double calc = npv(leg, spreadedCurve, includeSettlementDateFlows, sd, nd);
                return npv - calc;
            }
        };
        final Brent solver = new Brent();
        solver.setMaxEvaluations(maxIterations);
        final double step = 0.01;
        return solver.solve(objFunction, accuracy, guess, step);
    }

    public static double zSpread(final Leg leg, final double npv, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency) {
        return zSpread(leg, npv, discount, compounding, frequency, null);
    }

    public static double zSpread(final Leg leg, final double npv, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows) {
        return zSpread(leg, npv, discount, compounding, frequency, includeSettlementDateFlows, new Date());
    }

    public static double zSpread(final Leg leg, final double npv, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate) {
        return zSpread(leg, npv, discount, compounding, frequency, includeSettlementDateFlows, settlementDate,
                new Date());
    }

    public static double zSpread(final Leg leg, final double npv, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate, final double accuracy) {
        return zSpread(leg, npv, discount, compounding, frequency, includeSettlementDateFlows, settlementDate, npvDate,
                accuracy, 100);
    }

    public static double zSpread(final Leg leg, final double npv, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate, final double accuracy, final int maxIterations) {
        return zSpread(leg, npv, discount, compounding, frequency, includeSettlementDateFlows, settlementDate, npvDate,
                accuracy, maxIterations, 0.0);
    }

    /**
     * Convenience overload with the C++ canonical defaults {@code (accuracy=1e-10, maxIterations=100, guess=0.0)}.
     */
    public static double zSpread(final Leg leg, final double npv, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return zSpread(leg, npv, discount, compounding, frequency, includeSettlementDateFlows, settlementDate, npvDate,
                1.0e-10, 100, 0.0);
    }

    //
    // public Enums
    //

    /**
     * Duration type
     */
    public enum Duration {
        Simple, Macaulay, Modified
    }

    //
    // private inner classes
    //

    private static class IrrFinder implements Derivative {

        private final Leg leg;
        private final double npv;
        private final DayCounter dayCounter;
        private final Compounding compounding;
        private final Frequency frequency;
        private final Boolean includeSettlementDateFlows;
        private final Date settlementDate;
        private final Date npvDate;

        IrrFinder(final Leg leg, final double npv, final DayCounter dayCounter, final Compounding compounding,
                final Frequency frequency, final Boolean includeSettlementDateFlows, final Date settlementDate,
                final Date npvDate) {
            this.leg = leg;
            this.npv = npv;
            this.dayCounter = dayCounter;
            this.compounding = compounding;
            this.frequency = frequency;
            this.includeSettlementDateFlows = includeSettlementDateFlows;
            this.settlementDate = settlementDate == null || settlementDate.isNull()
                    ? new Settings().evaluationDate()
                    : settlementDate;
            this.npvDate = npvDate == null || npvDate.isNull() ? this.settlementDate : npvDate;
            checkSign();
        }

        @Override
        public double op(final double y) {
            return CashFlows.npv(leg, new InterestRate(y, dayCounter, compounding, frequency),
                    includeSettlementDateFlows, settlementDate, npvDate) - npv;
        }

        @Override
        public double derivative(final double y) {
            final InterestRate yield = new InterestRate(y, dayCounter, compounding, frequency);
            final double p = CashFlows.npv(leg, yield, includeSettlementDateFlows, settlementDate, npvDate);
            return -modifiedDuration(leg, yield, includeSettlementDateFlows, settlementDate, npvDate) * p;
        }

        /**
         * Depending on the sign of the market price, checks that cash flows of the opposite sign have been specified:
         * otherwise the IRR is nonsensical.
         */
        private void checkSign() {
            double lastSign = Math.signum(-npv);
            int signChanges = 0;
            for ( final CashFlow cf : leg ) {
                if ( !cf.hasOccurred(settlementDate, includeSettlementDateFlows)
                        && !cf.tradingExCoupon(settlementDate) ) {
                    final double thisSign = Math.signum(cf.amount());
                    if ( lastSign * thisSign < 0 ) {
                        signChanges++;
                    }
                    if ( thisSign != 0 ) {
                        lastSign = thisSign;
                    }
                }
            }
            QL.require(signChanges > 0,
                    "the given cash flows cannot result in the given market price due to their sign");
        }
    }
}
