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
import org.jquantlib.math.Constants;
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
import org.jquantlib.termstructures.yieldcurves.FlatForward;
import org.jquantlib.termstructures.yieldcurves.ZeroSpreadedTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;
import org.jquantlib.time.Period;
import org.jquantlib.time.TimeUnit;
import org.jquantlib.util.PolymorphicVisitor;
import org.jquantlib.util.Visitor;

/**
 * Cashflow-analysis functions
 *
 * @author Ueli Hofstetter
 * @author Richard Gomes
 */

//
// =================== W A R N I N G ================
//
// This class requires a total rewrite. See: http://bugs.jquantlib.org/view.php?id=357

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
    private final String no_cashflows = "no cashflows";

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
        final int nCashFlows = leg.size();
        QL.require(nCashFlows > 0, "no cashflows");
        final int nPricers = pricers.size();
        QL.require(nCashFlows >= nPricers,
                "mismatch between leg size (" + nCashFlows + ") and number of pricers (" + nPricers + ")");
        for ( int i = 0; i < nCashFlows; i++ ) {
            final FloatingRateCouponPricer p = i < nPricers ? pricers.get(i) : pricers.get(nPricers - 1);
            final PricerSetter setter = new PricerSetter(p);
            leg.get(i).accept(setter);
        }
    }

    //
    // public methods
    //

    /**
     * NPV of the cash flows. Mirrors C++
     * {@code CashFlows::npv(leg, discountCurve, includeSettlementDateFlows, settlementDate, npvDate)}
     * (ql/cashflows/cashflows.cpp:424-447).
     *
     * <p>Skips any cashflow that has already occurred or for which
     * {@link CashFlow#tradingExCoupon(Date) tradingExCoupon(settlementDate)}
     * is {@code true} (cashflows.cpp:441-443) — the ex-coupon filter that
     * goes hand-in-hand with {@code hasOccurred} in the C++ reference.
     * Phase 5e.5b-CFC-d-302.
     *
     * @param leg                        the cash-flow leg
     * @param discountCurve              discount-curve handle (raw, like the C++ reference)
     * @param includeSettlementDateFlows whether a flow on the settlement date is treated as still-pending (true) or as
     *                                   already paid (false)
     * @param settlementDate             the settlement date; if null, the curve's reference date is used
     * @param npvDate                    the date the NPV is discounted to; if null, the result is the dirty present
     *                                   value at {@code settlementDate}
     */
    public static double npv(final Leg leg, final YieldTermStructure discountCurve,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) {
        Date date = settlementDate;
        if ( date == null || date.isNull() ) {
            date = discountCurve.referenceDate();
        }

        double totalNPV = 0.0;
        for ( int i = 0; i < leg.size(); ++i ) {
            final CashFlow cf = leg.get(i);
            if ( !cf.hasOccurred(date, includeSettlementDateFlows) && !cf.tradingExCoupon(date) ) {
                totalNPV += cf.amount() * discountCurve.discount(cf.date());
            }
        }

        if ( npvDate == null || npvDate.isNull() ) {
            return totalNPV;
        }
        return totalNPV / discountCurve.discount(npvDate);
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
        for ( final CashFlow cf : leg ) {
            if ( cf.hasOccurred(settlementDate, includeSettlementDateFlows) ) {
                continue;
            }
            final double amount = amount(cf, settlementDate);
            discount *= y.discountFactor(stepwiseDiscountTime(cf, dc, npvDate, lastDate));
            lastDate = cf.date();
            npv += amount * discount;
        }
        return npv;
    }

    public static double npv(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return npv(leg, new InterestRate(yield, dayCounter, compounding, frequency), includeSettlementDateFlows,
                settlementDate, npvDate);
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

    /**
     * Basis-point sensitivity of the cash flows, discounted with a constant yield. Mirrors C++
     * {@code CashFlows::bps(leg, InterestRate, includeSettlementDateFlows, settlementDate, npvDate)}.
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

        final YieldTermStructure flatRate = new FlatForward(settlementDate, yield.rate(), yield.dayCounter(),
                yield.compounding(), yield.frequency());
        return bps(leg, flatRate, includeSettlementDateFlows, settlementDate, npvDate);
    }

    public static double bps(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return bps(leg, new InterestRate(yield, dayCounter, compounding, frequency), includeSettlementDateFlows,
                settlementDate, npvDate);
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
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return CashFlows.yield(leg, npv, dayCounter, compounding, frequency, includeSettlementDateFlows,
                settlementDate, npvDate, 1.0e-10, 100, 0.05);
    }

    /** Mirrors C++ {@code modifiedDuration} (cashflows.cpp). */
    private static double modifiedDuration(final Leg leg, final InterestRate y,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) {
        double P = 0.0;
        double t = 0.0;
        double dPdy = 0.0;
        final double r = y.rate();
        final int N = y.frequency().toInteger();
        Date lastDate = npvDate;
        final DayCounter dc = y.dayCounter();
        for ( final CashFlow cf : leg ) {
            if ( cf.hasOccurred(settlementDate, includeSettlementDateFlows) ) {
                continue;
            }
            final double c = amount(cf, settlementDate);
            t += stepwiseDiscountTime(cf, dc, npvDate, lastDate);
            final double B = y.discountFactor(t);
            P += c * B;
            switch ( y.compounding() ) {
            case Simple:
                dPdy -= c * B * B * t;
                break;
            case Compounded:
                dPdy -= c * t * B / (1.0 + r / N);
                break;
            case Continuous:
                dPdy -= c * B * t;
                break;
            case SimpleThenCompounded:
                if ( t <= 1.0 / N ) {
                    dPdy -= c * B * B * t;
                } else {
                    dPdy -= c * t * B / (1.0 + r / N);
                }
                break;
            default:
                throw new LibraryException("unknown compounding convention (" + y.compounding() + ")");
            }
            lastDate = cf.date();
        }
        if ( P == 0.0 ) {
            return 0.0;
        }
        return -dPdy / P;
    }

    /** Mirrors C++ {@code simpleDuration} (cashflows.cpp). */
    private static double simpleDuration(final Leg leg, final InterestRate y,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) {
        double P = 0.0;
        double dPdy = 0.0;
        double t = 0.0;
        Date lastDate = npvDate;
        final DayCounter dc = y.dayCounter();
        for ( final CashFlow cf : leg ) {
            if ( cf.hasOccurred(settlementDate, includeSettlementDateFlows) ) {
                continue;
            }
            final double c = amount(cf, settlementDate);
            t += stepwiseDiscountTime(cf, dc, npvDate, lastDate);
            final double B = y.discountFactor(t);
            P += c * B;
            dPdy += t * c * B;
            lastDate = cf.date();
        }
        if ( P == 0.0 ) {
            return 0.0;
        }
        return dPdy / P;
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

    public static double duration(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Duration type,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) {
        return duration(leg, new InterestRate(yield, dayCounter, compounding, frequency), type,
                includeSettlementDateFlows, settlementDate, npvDate);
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

        final DayCounter dc = y.dayCounter();
        double P = 0.0;
        double t = 0.0;
        double d2Pdy2 = 0.0;
        final double r = y.rate();
        final int N = y.frequency().toInteger();
        Date lastDate = npvDate;
        for ( final CashFlow cf : leg ) {
            if ( cf.hasOccurred(settlementDate, includeSettlementDateFlows) ) {
                continue;
            }
            final double c = amount(cf, settlementDate);
            t += stepwiseDiscountTime(cf, dc, npvDate, lastDate);
            final double B = y.discountFactor(t);
            P += c * B;
            switch ( y.compounding() ) {
            case Simple:
                d2Pdy2 += c * 2.0 * B * B * B * t * t;
                break;
            case Compounded:
                d2Pdy2 += c * B * t * (N * t + 1) / (N * (1 + r / N) * (1 + r / N));
                break;
            case Continuous:
                d2Pdy2 += c * B * t * t;
                break;
            case SimpleThenCompounded:
                if ( t <= 1.0 / N ) {
                    d2Pdy2 += c * 2.0 * B * B * B * t * t;
                } else {
                    d2Pdy2 += c * B * t * (N * t + 1) / (N * (1 + r / N) * (1 + r / N));
                }
                break;
            default:
                throw new LibraryException("unknown compounding convention (" + y.compounding() + ")");
            }
            lastDate = cf.date();
        }
        if ( P == 0.0 ) {
            return 0.0;
        }
        return d2Pdy2 / P;
    }

    public static double convexity(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return convexity(leg, new InterestRate(yield, dayCounter, compounding, frequency),
                includeSettlementDateFlows, settlementDate, npvDate);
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
        final double gamma = (convexity / 100.0) * npv * (shift * shift);
        return delta + 0.5 * gamma;
    }

    public static double basisPointValue(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return basisPointValue(leg, new InterestRate(yield, dayCounter, compounding, frequency),
                includeSettlementDateFlows, settlementDate, npvDate);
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

    public static double yieldValueBasisPoint(final Leg leg, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return yieldValueBasisPoint(leg, new InterestRate(yield, dayCounter, compounding, frequency),
                includeSettlementDateFlows, settlementDate, npvDate);
    }

    //
    // C++-style static overloads (mirror QuantLib::CashFlows static API)
    //

    /**
     * Iterator-style "next cash flow" helper used by {@link #accruedAmount(Leg, boolean, Date)}; returns the index of
     * the first {@code CashFlow} not yet occurred relative to {@code settlementDate}, or {@code leg.size()} if none.
     *
     * <p>Mirrors C++ {@code CashFlows::nextCashFlow}
     * (cashflows.cpp:101-117).
     */
    public static int nextCashFlow(final Leg leg, final boolean includeSettlementDateFlows, Date settlementDate) {
        if ( leg.isEmpty() ) {
            return 0;
        }
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        for ( int i = 0; i < leg.size(); ++i ) {
            if ( !leg.get(i).hasOccurred(settlementDate, includeSettlementDateFlows) ) {
                return i;
            }
        }
        return leg.size();
    }

    /**
     * Accrued amount of a leg. Mirrors C++
     * {@code CashFlows::accruedAmount(leg, includeSettlementDateFlows, settlementDate)} (cashflows.cpp:376-393).
     *
     * <p>Sums {@link Coupon#accruedAmount(Date)} across all coupons whose
     * payment date equals the next cash-flow's payment date.
     */
    public static double accruedAmount(final Leg leg, final boolean includeSettlementDateFlows, Date settlementDate) {
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        final int idx = nextCashFlow(leg, includeSettlementDateFlows, settlementDate);
        if ( idx >= leg.size() ) {
            return 0.0;
        }
        final Date paymentDate = leg.get(idx).date();
        double result = 0.0;
        for ( int i = idx; i < leg.size() && leg.get(i).date().equals(paymentDate); ++i ) {
            final CashFlow cf = leg.get(i);
            if ( cf instanceof Coupon ) {
                result += ((Coupon) cf).accruedAmount(settlementDate);
            }
        }
        return result;
    }

    /**
     * Accrued amount with default settlement date. Mirrors C++
     * {@code CashFlows::accruedAmount(leg, includeSettlementDateFlows)} (header default
     * {@code settlementDate = Date()}) which dispatches to the three-arg form and falls back to
     * {@link Settings#evaluationDate()}. Phase 5e.5b-CFC-d-97.
     */
    public static double accruedAmount(final Leg leg, final boolean includeSettlementDateFlows) {
        return accruedAmount(leg, includeSettlementDateFlows, new Date());
    }

    /**
     * Accrued time-period of a leg. Mirrors C++
     * {@code CashFlows::accruedPeriod(leg, includeSettlementDateFlows, settlementDate)} (cashflows.cpp:340-356).
     * Returns the day-count fraction from the active coupon's accrual-start date up to {@code settlementDate}, using
     * the coupon's day counter and reference period; returns 0 when no still-pending cashflow exists.
     *
     * <p>Inlines C++ {@code Coupon::accruedPeriod(d)} (coupon.cpp:57-69)
     * since the JQL {@link Coupon} base class doesn't yet expose that accessor. Phase 5e.5b-CFC-d-97.
     */
    public static double accruedPeriod(final Leg leg, final boolean includeSettlementDateFlows, Date settlementDate) {
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        final int idx = nextCashFlow(leg, includeSettlementDateFlows, settlementDate);
        if ( idx >= leg.size() ) {
            return 0.0;
        }
        final Date paymentDate = leg.get(idx).date();
        for ( int i = idx; i < leg.size() && leg.get(i).date().equals(paymentDate); ++i ) {
            final CashFlow cf = leg.get(i);
            if (cf instanceof Coupon cp) {
                if ( settlementDate.le(cp.accrualStartDate()) || settlementDate.gt(cp.date()) ) {
                    return 0.0;
                }
                final Date exDate = cp.exCouponDate();
                final boolean tradingEx = exDate != null && !exDate.isNull() && settlementDate.ge(exDate);
                if ( tradingEx ) {
                    final Date hi = settlementDate.ge(cp.accrualEndDate()) ? settlementDate : cp.accrualEndDate();
                    return -cp.dayCounter()
                            .yearFraction(settlementDate, hi, cp.referencePeriodStart(), cp.referencePeriodEnd());
                }
                final Date hi = settlementDate.le(cp.accrualEndDate()) ? settlementDate : cp.accrualEndDate();
                return cp.dayCounter()
                        .yearFraction(cp.accrualStartDate(), hi, cp.referencePeriodStart(), cp.referencePeriodEnd());
            }
        }
        return 0.0;
    }

    /**
     * Accrued time-period with default settlement date. Mirrors C++ header default {@code settlementDate = Date()}.
     * Phase 5e.5b-CFC-d-97.
     */
    public static double accruedPeriod(final Leg leg, final boolean includeSettlementDateFlows) {
        return accruedPeriod(leg, includeSettlementDateFlows, new Date());
    }

    /**
     * Accrued days of a leg. Mirrors C++
     * {@code CashFlows::accruedDays(leg, includeSettlementDateFlows, settlementDate)} (cashflows.cpp:358-374). Returns
     * the day count from the active coupon's accrual-start date up to {@code settlementDate}, using the coupon's day
     * counter; returns 0 when no still-pending cashflow exists.
     *
     * <p>Inlines C++ {@code Coupon::accruedDays(d)} (coupon.cpp:71-78).
     * Phase 5e.5b-CFC-d-97.
     */
    public static long accruedDays(final Leg leg, final boolean includeSettlementDateFlows, Date settlementDate) {
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlementDate = new Settings().evaluationDate();
        }
        final int idx = nextCashFlow(leg, includeSettlementDateFlows, settlementDate);
        if ( idx >= leg.size() ) {
            return 0L;
        }
        final Date paymentDate = leg.get(idx).date();
        for ( int i = idx; i < leg.size() && leg.get(i).date().equals(paymentDate); ++i ) {
            final CashFlow cf = leg.get(i);
            if (cf instanceof Coupon cp) {
                if ( settlementDate.le(cp.accrualStartDate()) || settlementDate.gt(cp.date()) ) {
                    return 0L;
                }
                final Date hi = settlementDate.le(cp.accrualEndDate()) ? settlementDate : cp.accrualEndDate();
                return cp.dayCounter().dayCount(cp.accrualStartDate(), hi);
            }
        }
        return 0L;
    }

    /**
     * Accrued days with default settlement date. Mirrors C++ header default {@code settlementDate = Date()}. Phase
     * 5e.5b-CFC-d-97.
     */
    public static long accruedDays(final Leg leg, final boolean includeSettlementDateFlows) {
        return accruedDays(leg, includeSettlementDateFlows, new Date());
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
            final Compounding compounding, final Frequency frequency, final boolean includeSettlementDateFlows,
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
            final Compounding compounding, final Frequency frequency, final boolean includeSettlementDateFlows,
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

    /**
     * Convenience overload with the C++ canonical defaults {@code (accuracy=1e-10, maxIterations=100, guess=0.0)}.
     */
    public static double zSpread(final Leg leg, final double npv, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, final boolean includeSettlementDateFlows,
            final Date settlementDate, final Date npvDate) {
        return zSpread(leg, npv, discount, compounding, frequency, includeSettlementDateFlows, settlementDate, npvDate,
                1.0e-10, 100, 0.0);
    }

    /**
     * Earliest date of the leg: a {@link Coupon}'s accrual start date, or a plain cashflow's payment date.
     * <p>
     * Mirrors C++ v1.43 {@code CashFlows::startDate} ({@code ql/cashflows/cashflows.cpp:38}). The previous Java code
     * cast every element to {@code Coupon} unconditionally, which threw on legs holding plain cashflows — exactly the
     * shape a cross-currency leg takes once its notional exchanges are attached.
     */
    public Date startDate(final Leg cashflows) {
        QL.require(!cashflows.isEmpty(), no_cashflows);
        Date d = Date.maxDate();
        for ( int i = 0; i < cashflows.size(); ++i ) {
            final CashFlow cf = cashflows.get(i);
            final Date candidate = (cf instanceof Coupon) ? ((Coupon) cf).accrualStartDate() : cf.date();
            d = Date.min(candidate, d);
        }
        return d;
    }

    /**
     * Latest date of the leg: a {@link Coupon}'s accrual end date, or a plain cashflow's payment date.
     * <p>
     * Mirrors C++ v1.43 {@code CashFlows::maturityDate} ({@code ql/cashflows/cashflows.cpp:52}). The previous Java code
     * used the payment date for coupons too, which differs whenever a payment lag or a payment-calendar adjustment
     * pushes the payment past the accrual end.
     */
    public Date maturityDate(final Leg cashflows) {
        QL.require(!cashflows.isEmpty(), no_cashflows);
        Date d = Date.minDate();
        for ( int i = 0; i < cashflows.size(); i++ ) {
            final CashFlow cf = cashflows.get(i);
            final Date candidate = (cf instanceof Coupon) ? ((Coupon) cf).accrualEndDate() : cf.date();
            d = Date.max(d, candidate);
        }
        return d;
    }

    public double npv(final Leg cashflows, final Handle< YieldTermStructure > discountCurve, final Date settlementDate,
            final Date npvDate) {
        return npv(cashflows, discountCurve, settlementDate, npvDate, 0);
    }

    /**
     * NPV of the cash flows.
     * <p>
     * The NPV is the sum of the cash flows, each discounted according to the given term structure.
     *
     * @param cashflows
     * @param discountCurve
     * @param settlementDate
     * @param npvDate
     * @param exDividendDays
     * @return
     */
    public double npv(final Leg cashflows, final Handle< YieldTermStructure > discountCurve, final Date settlementDate,
            final Date npvDate, final int exDividendDays) {

        Date date = settlementDate;
        if ( date.isNull() ) {
            date = discountCurve.currentLink().referenceDate();
        }

        double totalNPV = 0.0;
        for ( int i = 0; i < cashflows.size(); ++i ) {
            if ( !cashflows.get(i).hasOccurred(date.add(exDividendDays))
                    && !cashflows.get(i).tradingExCoupon(date) ) {
                totalNPV += cashflows.get(i).amount() * discountCurve.currentLink().discount(cashflows.get(i).date());
            }
        }

        if ( npvDate.isNull() )
            return totalNPV;
        else
            return totalNPV / discountCurve.currentLink().discount(npvDate);
    }

    //
    // Z-spread functions
    //
    // Faithful Java port of CashFlows::npv(zSpread) and CashFlows::zSpread
    // from ql/cashflows/cashflows.cpp v1.42.1 (lines 1144-1240). Both wrap
    // a {@link ZeroSpreadedTermStructure} over the supplied discount curve
    // and re-use the static NPV machinery already in this class.
    //

    public double npv(final Leg leg, final Handle< YieldTermStructure > discountCurve) {
        return npv(leg, discountCurve, new Date(), new Date(), 0);
    }

    /** The NPV with a constant yield; the settings decide on the flows of the settlement date. */
    public double npv(final Leg cashflows, final InterestRate irr, final Date settlementDate) {
        return npv(cashflows, irr, null, settlementDate, null);
    }

    public double npv(final Leg leg, final InterestRate interestRate) {
        return npv(leg, interestRate, new Date());
    }

    /*
     * BPS Functions implied from quantlib default variables
     * since we cannot assign variables to defaults in the parameter lists of functions,
     * we use function chaining to effectively assign a single default at each level.
     */

    public double bps(final Leg cashflows, final Handle< YieldTermStructure > discountCurve) {
        // default variable of settlement date
        return bps(cashflows, discountCurve, new Settings().evaluationDate());
    }

    public double bps(final Leg cashflows, final Handle< YieldTermStructure > discountCurve,
            final Date settlementDate) {
        // C++ default: npvDate = Date() (null) — no NPV-date normalization.
        // Previously passed settlementDate as npvDate, which caused
        // BPSCalculator.result() to divide by discount(settlementDate). When
        // the curve reference date is after the settlementDate (e.g. one-day
        // offset for InterpolatedZeroCurve) this threw "date before reference
        // date". Matches C++ CashFlows::bps(leg, curve, settlementDate) which
        // defaults npvDate = Date(). Phase 2y A.1 align.
        return bps(cashflows, discountCurve, settlementDate, new Date());
    }

    public double bps(final Leg cashflows, final Handle< YieldTermStructure > discountCurve, final Date settlementDate,
            final Date npvDate) {
        // default variable of ex-dividend days
        return bps(cashflows, discountCurve, settlementDate, npvDate, 0);
    }


    /*
     * Acutal BPS Functions ported from quantlib
     */

    /**
     * Basis-point sensitivity of the cash flows.
     * <p>
     * The result is the change in NPV due to a uniform 1-basis-point change in the rate paid by the cash flows. The
     * change for each coupon is discounted according to the given term structure.
     */
    public double bps(final Leg cashflows, final Handle< YieldTermStructure > discountCurve, final Date settlementDate,
            final Date npvDate, final int exDividendDays) {

        Date date = settlementDate;
        if ( date.isNull() ) {
            date = discountCurve.currentLink().referenceDate();
        }

        final BPSCalculator calc = new BPSCalculator(discountCurve, npvDate);
        for ( int i = 0; i < cashflows.size(); ++i ) {
            if ( !cashflows.get(i).hasOccurred(date.add(exDividendDays))
                    && !cashflows.get(i).tradingExCoupon(date) ) {
                cashflows.get(i).accept(calc);
            }
        }
        return basisPoint_ * calc.result();
    }

    /** The basis-point sensitivity with a constant yield; the settings decide on the flows of the settlement date. */
    public double bps(final Leg cashflows, final InterestRate irr, final Date settlementDate) {
        return bps(cashflows, irr, null, settlementDate, null);
    }

    /**
     * Non-sensitive NPV: the present value of all cash-flows that are not {@link Coupon}s (typically the redemption
     * leg), i.e. the portion of the NPV that does not move with a uniform 1-bp shift in the coupon rate. Mirrors the
     * {@code nonSensNPV_} accumulator inside C++ {@code BPSCalculator::visit(CashFlow&)} (cashflows.cpp:410-413),
     * divided by {@code discount(npvDate)} to keep parity with {@link #npv(Leg, Handle, Date, Date, int)} and
     * {@link #bps(Leg, Handle, Date, Date, int)}.
     *
     * <p>Phase 5e.5b-CFC-d-118 — extracted so {@link #atmRate} can subtract
     * the redemption NPV per C++ {@code CashFlows::atmRate} (cashflows.cpp: 509-551).
     */
    public double nonSensNPV(final Leg leg, final Handle< YieldTermStructure > discountCurve, final Date settlementDate,
            final Date npvDate, final int exDividendDays) {
        Date date = settlementDate;
        if ( date.isNull() ) {
            date = discountCurve.currentLink().referenceDate();
        }
        double total = 0.0;
        for ( int i = 0; i < leg.size(); ++i ) {
            final CashFlow cf = leg.get(i);
            if ( cf.hasOccurred(date.add(exDividendDays)) || cf.tradingExCoupon(date) ) {
                continue;
            }
            // C++ BPSCalculator visits CashFlow (non-Coupon) here. Coupons go
            // through the Coupon-overload (which only fills bps_).
            if ( !(cf instanceof Coupon) ) {
                total += cf.amount() * discountCurve.currentLink().discount(cf.date());
            }
        }
        if ( npvDate.isNull() ) {
            return total;
        }
        return total / discountCurve.currentLink().discount(npvDate);
    }

    /**
     * At-the-money rate of the cash flows.
     * <p>
     * The result is the fixed rate for which a fixed rate cash flow vector, equivalent to the input vector, has the
     * required NPV according to the given term structure. If the required NPV is not given, the input cash flow
     * vector's NPV is used instead.
     *
     * <p>Phase 5e.5b-CFC-d-118 align: mirrors C++ {@code CashFlows::atmRate}
     * (cashflows.cpp:509-551) by splitting out the non-sensitive (redemption) NPV before dividing by BPS. Previously
     * returned {@code basisPoint_ * npv / bps} which double-counted the redemption leg when the leg contained a
     * redemption flow.
     */
    public double atmRate(final Leg leg, final Handle< YieldTermStructure > discountCurve, final Date settlementDate,
            final Date npvDate, final int exDividendDays, double npv) {
        final double bps = bps(leg, discountCurve, settlementDate, npvDate, exDividendDays);
        if ( npv == 0 ) {
            npv = npv(leg, discountCurve, settlementDate, npvDate, exDividendDays);
        }
        final double nonSens = nonSensNPV(leg, discountCurve, settlementDate, npvDate, exDividendDays);
        final double target = npv - nonSens;
        if ( target == 0.0 ) {
            return 0.0;
        }
        QL.require(bps != 0.0, "null bps: impossible atm rate");
        return basisPoint_ * target / bps;
    }

    public double atmRate(final Leg leg, final Handle< YieldTermStructure > discountCurve) {
        return atmRate(leg, discountCurve, new Date(), new Date(), 0, 0);
    }

    /** The implied internal rate of return; the settings decide on the flows of the settlement date. */
    public double irr(final Leg cashflows, final double marketPrice, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Date settlementDate, final double tolerance,
            final int maxIterations, final double guess) {
        return CashFlows.yield(cashflows, marketPrice, dayCounter, compounding, frequency, null, settlementDate, null,
                tolerance, maxIterations, guess);
    }

    public double irr(final Leg leg, final double marketPrice, final DayCounter dayCounter,
            final Compounding compounding) {
        return irr(leg, marketPrice, dayCounter, compounding, Frequency.NoFrequency, new Date(), 1.0e-10, 100, 0.05);
    }

    public double duration(final Leg leg, final InterestRate y, final Duration duration, final Date settlementDate) {
        return duration(leg, y, duration, null, settlementDate, null);
    }

    public double duration(final Leg leg, final InterestRate y) {
        return duration(leg, y, Duration.Modified, new Date());
    }

    public double convexity(final Leg cashFlows, final InterestRate rate, final Date settlementDate) {
        return convexity(cashFlows, rate, null, settlementDate, null);
    }

    public double convexity(final Leg leg, final InterestRate y) {
        return convexity(leg, y, new Date());
    }

    final public int previousCashFlow(final Leg leg) {
        return previousCashFlow(leg, new Date());
    }

    final public int previousCashFlow(final Leg leg, Date refDate) {
        if ( refDate.isNull() ) {
            refDate = new Settings().evaluationDate();
        }

        if ( !(leg.get(0).hasOccurred(refDate)) )
            return leg.size();

        final int i = nextCashFlowIndex(leg, refDate);
        final Date beforeLastPaymentDate = leg.get(i - 1).date();// (*--i)->date()-1;
        return nextCashFlowIndex(leg, beforeLastPaymentDate);
    }

    final public double previousCouponRate(final Leg cashFlows) {
        return previousCouponRate(cashFlows, new Date());
    }

    final public double previousCouponRate(final Leg cashFlows, final Date settlement) {
        final int cf = previousCashFlow(cashFlows, settlement);
        return couponRate(cashFlows, cashFlows, cf);
    }

    final public double nextCouponRate(final Leg leg) {
        return nextCouponRate(leg, new Date());
    }

    final public double nextCouponRate(final Leg cashFlows, final Date settlement) {
        final int cf = nextCashFlowIndex(cashFlows, settlement);
        return couponRate(cashFlows, cashFlows, cf);
    }

    /**
     * NOTE: should return null when no cashflow could be found!
     *
     * @param cashFlows
     * @param settlement
     * @return
     */
    final public CashFlow nextCashFlow(final Leg cashFlows, Date settlement) {
        if ( settlement.isNull() ) {
            settlement = new Settings().evaluationDate();
        }
        for ( int i = 0; i < cashFlows.size(); ++i ) {
            // the first coupon paying after d is the one we're after
            if ( !cashFlows.get(i).hasOccurred(settlement) )
                return cashFlows.get(i);
        }
        return null;// cashFlows.get(cashFlows.size());
    }

    /**
     * NOTE: returns the index! for cashflow.end() the returned index would throw a index out of bounds exception
     *
     * @param cashFlows
     * @param settlement
     * @return
     */
    final public int nextCashFlowIndex(final Leg cashFlows, Date settlement) {
        if ( settlement.isNull() ) {
            settlement = new Settings().evaluationDate();
        }
        for ( int i = 0; i < cashFlows.size(); ++i ) {
            // the first coupon paying after d is the one we're after
            if ( !cashFlows.get(i).hasOccurred(settlement) )
                return i;
        }
        return cashFlows.size();
    }

    final public CashFlow nextCashFlow(final Leg cashFlows) {
        return nextCashFlow(cashFlows, new Date());
    }

    final public double yieldValueBasisPoint(final Leg leg, final InterestRate y, final Date settlementDate) {
        return yieldValueBasisPoint(leg, y, null, settlementDate, null);
    }

    final public double yieldValueBasisPoint(final Leg leg, final InterestRate y) {
        return yieldValueBasisPoint(leg, y, new Date());
    }

    // utility functions
    final public double couponRate(final Leg leg, final Leg iteratorLeg, final int iteratorIndex) {
        if ( iteratorLeg.size() <= iteratorIndex )
            return 0.0;

        final Date paymentDate = iteratorLeg.get(iteratorIndex).date();
        boolean firstCouponFound = false;
        /* @Real */
        double nominal = Constants.NULL_REAL;
        /* @Time */
        double accrualPeriod = Constants.NULL_TIME;
        DayCounter dc = null;
        /* @Rate */
        double result = 0.0;

        for ( int i = iteratorIndex; i < leg.size(); i++ ) {
            final CashFlow cf = iteratorLeg.get(i);
            if ( cf.date().eq(paymentDate) ) {
                if (cf instanceof Coupon cp) {
                    if ( firstCouponFound ) {
                        QL.require(
                                nominal == cp.nominal() && accrualPeriod == cp.accrualPeriod() && dc == cp.dayCounter(),
                                "cannot aggregate two different coupons");
                    } else {
                        firstCouponFound = true;
                        nominal = cp.nominal();
                        accrualPeriod = cp.accrualPeriod();
                        dc = cp.dayCounter();
                    }
                    result += cp.rate();
                }
            }
        }
        QL.ensure((firstCouponFound), "next cashflow (" + paymentDate + ") is not a coupon");
        return result;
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

    private class BPSCalculator implements PolymorphicVisitor {

        private static final String UNKNOWN_VISITABLE = "unknow visitable object";

        private final Handle< YieldTermStructure > termStructure;
        private final Date npvDate;

        private double result;

        public BPSCalculator(final Handle< YieldTermStructure > termStructure, final Date npvDate) {
            this.termStructure = termStructure;
            this.npvDate = npvDate;
            this.result = 0.0;
        }

        public double result() {
            if ( npvDate.isNull() )
                return result;
            else
                return result / termStructure.currentLink().discount(npvDate);
        }

        //
        // private inner classes
        //

        @Override
        @SuppressWarnings("unchecked") // raw cast to the method-level CashFlow type-param;
                                        // the runtime isAssignableFrom guards verify type
                                        // compatibility at the call site.
        public < CashFlow > Visitor< CashFlow > visitor(final Class< ? extends CashFlow > klass) {

            // Coupon is a CashFlow, therefore any Coupon types will never
            // reach the CashFlowVisitor branch — they always match the
            // Coupon branch first.
            if ( Coupon.class.isAssignableFrom(klass) )
                return (Visitor< CashFlow >) new CouponVisitor();
            if ( org.jquantlib.cashflow.CashFlow.class.isAssignableFrom(klass) )
                return (Visitor< CashFlow >) new CashFlowVisitor();
            throw new LibraryException(UNKNOWN_VISITABLE); // QA:[RG]::verified
        }

        private class CashFlowVisitor implements Visitor< CashFlow > {
            @Override
            public void visit(final CashFlow o) {
                // nothing
            }
        }

        //
        // implements PolymorphicVisitor
        //

        private class CouponVisitor implements Visitor< CashFlow > {
            @Override
            public void visit(final CashFlow o) {
                final Coupon c = (Coupon) o;
                result += c.accrualPeriod() * c.nominal() * termStructure.currentLink().discount(c.date());
            }
        }
    }
}
