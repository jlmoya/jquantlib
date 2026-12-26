/*
 Copyright (C) 2026 JQuantLib migration contributors.

 This source code is release under the BSD License.
 See LICENSE.TXT in the project root for licence terms.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2007, 2008, 2009, 2010 Ferdinando Ametrano
 Copyright (C) 2007 Chiara Fornarola
 Copyright (C) 2009 StatPro Italia srl
 Copyright (C) 2009 Nathan Abbott

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <https://www.quantlib.org/license.shtml>.
*/
package org.jquantlib.pricingengines.bond;

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.CashFlows.Duration;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.Bond;
import org.jquantlib.instruments.Bond.Price;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;

/**
 * Bond adapters of {@link CashFlows} functions. Port of
 * {@code ql/pricingengines/bond/bondfunctions.{hpp,cpp}}.
 *
 * <p>These adapters call into {@link CashFlows} passing as input the bond
 * cashflows, the dirty price (i.e. NPV) calculated from the clean price, the bond settlement date (unless another date
 * is given), zero ex-dividend days, and excluding any cashflow on the settlement date
 * ({@code includeSettlementDateFlows = false}).
 *
 * <p>Prices are always clean, as per market convention.
 *
 * <p>The C++ {@code BondFunctions} struct is rendered as a Java class with
 * a private constructor and {@code static} methods.
 */
public final class BondFunctions {

    private BondFunctions() {
        // utility class
    }

    public static Date startDate(final Bond bond) {
        return CashFlows.startDate(bond.cashflows());
    }

    //
    // Date inspectors
    //

    public static Date maturityDate(final Bond bond) {
        return CashFlows.maturityDate(bond.cashflows());
    }

    public static boolean isTradable(final Bond bond) {
        return isTradable(bond, new Date());
    }

    public static boolean isTradable(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        return bond.notional(settlement) != 0.0;
    }

    private static Date orSettlementDate(final Bond bond, final Date date) {
        return date == null || date.isNull() ? bond.settlementDate() : date;
    }

    private static void checkTradable(final Bond bond, final Date settlement) {
        QL.require(isTradable(bond, settlement),
                "non tradable at " + settlement + " (maturity being " + bond.maturityDate() + ")");
    }

    //
    // Cash flow and coupon inspectors
    //

    /** The index of the last cash flow that has occurred, or -1. */
    public static int previousCashFlow(final Bond bond, final Date settlement) {
        return CashFlows.previousCashFlow(bond.cashflows(), false, orSettlementDate(bond, settlement));
    }

    public static int previousCashFlow(final Bond bond) {
        return previousCashFlow(bond, new Date());
    }

    /** The index of the first cash flow that has not occurred, or the number of cash flows. */
    public static int nextCashFlow(final Bond bond, final Date settlement) {
        return CashFlows.nextCashFlow(bond.cashflows(), false, orSettlementDate(bond, settlement));
    }

    public static int nextCashFlow(final Bond bond) {
        return nextCashFlow(bond, new Date());
    }

    public static Date previousCashFlowDate(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        return CashFlows.previousCashFlowDate(bond.cashflows(), false, settlement);
    }

    public static Date previousCashFlowDate(final Bond bond) {
        return previousCashFlowDate(bond, new Date());
    }

    public static Date nextCashFlowDate(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        return CashFlows.nextCashFlowDate(bond.cashflows(), false, settlement);
    }

    public static Date nextCashFlowDate(final Bond bond) {
        return nextCashFlowDate(bond, new Date());
    }

    public static double previousCashFlowAmount(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        return CashFlows.previousCashFlowAmount(bond.cashflows(), false, settlement);
    }

    public static double previousCashFlowAmount(final Bond bond) {
        return previousCashFlowAmount(bond, new Date());
    }

    public static double nextCashFlowAmount(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        return CashFlows.nextCashFlowAmount(bond.cashflows(), false, settlement);
    }

    public static double nextCashFlowAmount(final Bond bond) {
        return nextCashFlowAmount(bond, new Date());
    }

    public static double previousCouponRate(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        return CashFlows.previousCouponRate(bond.cashflows(), false, settlement);
    }

    public static double nextCouponRate(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        return CashFlows.nextCouponRate(bond.cashflows(), false, settlement);
    }

    public static double previousCouponRate(final Bond bond) {
        return previousCouponRate(bond, new Date());
    }

    public static double nextCouponRate(final Bond bond) {
        return nextCouponRate(bond, new Date());
    }

    public static Date accrualStartDate(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.accrualStartDate(bond.cashflows(), false, settlement);
    }

    public static Date accrualStartDate(final Bond bond) {
        return accrualStartDate(bond, new Date());
    }

    public static Date accrualEndDate(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.accrualEndDate(bond.cashflows(), false, settlement);
    }

    public static Date accrualEndDate(final Bond bond) {
        return accrualEndDate(bond, new Date());
    }

    public static Date referencePeriodStart(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.referencePeriodStart(bond.cashflows(), false, settlement);
    }

    public static Date referencePeriodStart(final Bond bond) {
        return referencePeriodStart(bond, new Date());
    }

    public static Date referencePeriodEnd(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.referencePeriodEnd(bond.cashflows(), false, settlement);
    }

    public static Date referencePeriodEnd(final Bond bond) {
        return referencePeriodEnd(bond, new Date());
    }

    public static double accrualPeriod(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.accrualPeriod(bond.cashflows(), false, settlement);
    }

    public static double accrualPeriod(final Bond bond) {
        return accrualPeriod(bond, new Date());
    }

    public static long accrualDays(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.accrualDays(bond.cashflows(), false, settlement);
    }

    public static long accrualDays(final Bond bond) {
        return accrualDays(bond, new Date());
    }

    public static double accruedPeriod(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.accruedPeriod(bond.cashflows(), false, settlement);
    }

    public static double accruedPeriod(final Bond bond) {
        return accruedPeriod(bond, new Date());
    }

    public static long accruedDays(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.accruedDays(bond.cashflows(), false, settlement);
    }

    public static long accruedDays(final Bond bond) {
        return accruedDays(bond, new Date());
    }

    public static double accruedAmount(final Bond bond) {
        return accruedAmount(bond, new Date());
    }

    /** Accrued amount per 100 of the notional, 0 if the bond is not tradable. */
    public static double accruedAmount(final Bond bond, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        if ( !isTradable(bond, settlement) ) {
            return 0.0;
        }
        return CashFlows.accruedAmount(bond.cashflows(), false, settlement) * 100.0 / bond.notional(settlement);
    }

    public static double cleanPrice(final Bond bond, final YieldTermStructure discountCurve) {
        return cleanPrice(bond, discountCurve, new Date());
    }

    //
    // YieldTermStructure functions
    //

    public static double cleanPrice(final Bond bond, final YieldTermStructure discountCurve, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        return dirtyPrice(bond, discountCurve, settlement) - bond.accruedAmount(settlement);
    }

    public static double dirtyPrice(final Bond bond, final YieldTermStructure discountCurve) {
        return dirtyPrice(bond, discountCurve, new Date());
    }

    public static double dirtyPrice(final Bond bond, final YieldTermStructure discountCurve, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        QL.require(isTradable(bond, settlement),
                "non tradable at " + settlement + " settlement date (maturity being " + bond.maturityDate() + ")");
        return CashFlows.npv(bond.cashflows(), discountCurve, false, settlement, null) * 100.0
                / bond.notional(settlement);
    }

    public static double bps(final Bond bond, final YieldTermStructure discountCurve) {
        return bps(bond, discountCurve, new Date());
    }

    public static double bps(final Bond bond, final YieldTermStructure discountCurve, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.bps(bond.cashflows(), discountCurve, false, settlement, null) * 100.0
                / bond.notional(settlement);
    }

    public static double atmRate(final Bond bond, final YieldTermStructure discountCurve) {
        return atmRate(bond, discountCurve, new Date(), new Price());
    }

    public static double atmRate(final Bond bond, final YieldTermStructure discountCurve, final Date settlement) {
        return atmRate(bond, discountCurve, settlement, new Price());
    }

    /**
     * Mirrors C++ {@code BondFunctions::atmRate(bond, discountCurve, settlement, price)} (bondfunctions.cpp:280-304).
     *
     * <p>If {@code price} is invalid (default-constructed, no amount), the
     * underlying {@link CashFlows#atmRate} computes its own NPV from the leg. Otherwise the dirty NPV is derived from
     * the supplied price (with accrued added if the price is clean), scaled by the bond notional.
     */
    public static double atmRate(final Bond bond, final YieldTermStructure discountCurve, Date settlement,
            final Price price) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        Double npv = null;
        if ( price != null && price.isValid() ) {
            double dirty = price.amount();
            if ( price.type() == Price.Type.Clean ) {
                dirty += bond.accruedAmount(settlement);
            }
            final double currentNotional = bond.notional(settlement);
            npv = dirty / 100.0 * currentNotional;
        }
        return CashFlows.atmRate(bond.cashflows(), discountCurve, false, settlement, settlement, npv);
    }

    public static double cleanPrice(final Bond bond, final InterestRate yield) {
        return cleanPrice(bond, yield, new Date());
    }

    //
    // Yield (a.k.a. Internal Rate of Return, IRR) functions
    //

    public static double cleanPrice(final Bond bond, final InterestRate yield, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        return dirtyPrice(bond, yield, settlement) - bond.accruedAmount(settlement);
    }

    public static double cleanPrice(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return cleanPrice(bond, yield, dayCounter, compounding, frequency, new Date());
    }

    public static double cleanPrice(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Date settlement) {
        return cleanPrice(bond, new InterestRate(yield, dayCounter, compounding, frequency), settlement);
    }

    public static double dirtyPrice(final Bond bond, final InterestRate yield) {
        return dirtyPrice(bond, yield, new Date());
    }

    public static double dirtyPrice(final Bond bond, final InterestRate yield, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.npv(bond.cashflows(), yield, false, settlement, settlement) * 100.0 / bond.notional(
                settlement);
    }

    public static double dirtyPrice(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Date settlement) {
        return dirtyPrice(bond, new InterestRate(yield, dayCounter, compounding, frequency), settlement);
    }

    public static double dirtyPrice(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return dirtyPrice(bond, yield, dayCounter, compounding, frequency, new Date());
    }

    public static double bps(final Bond bond, final InterestRate yield) {
        return bps(bond, yield, new Date());
    }

    public static double bps(final Bond bond, final InterestRate yield, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.bps(bond.cashflows(), yield, false, settlement, settlement) * 100.0 / bond.notional(
                settlement);
    }

    public static double bps(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Date settlement) {
        return bps(bond, new InterestRate(yield, dayCounter, compounding, frequency), settlement);
    }

    public static double bps(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return bps(bond, yield, dayCounter, compounding, frequency, new Date());
    }

    /**
     * Yield from a (clean or dirty) price. Mirrors C++
     * {@code BondFunctions::yield(bond, price, dayCounter, compounding, frequency, settlement, accuracy, maxIterations,
     * guess)} (bondfunctions.cpp:373-387).
     */
    public static double yield(final Bond bond, final Price price, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return BondFunctions.yield(bond, price, dayCounter, compounding, frequency, new Date(), 1.0e-10, 100, 0.05);
    }

    public static double yield(final Bond bond, final Price price, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Date settlement) {
        return BondFunctions.yield(bond, price, dayCounter, compounding, frequency, settlement, 1.0e-10, 100, 0.05);
    }

    public static double yield(final Bond bond, final Price price, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, Date settlement, final double accuracy,
            final int maxIterations, final double guess) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        double amount = price.amount();
        if ( price.type() == Price.Type.Clean ) {
            amount += bond.accruedAmount(settlement);
        }
        amount /= 100.0 / bond.notional(settlement);

        return CashFlows.yield(bond.cashflows(), amount, dayCounter, compounding, frequency, false, settlement,
                settlement, accuracy, maxIterations, guess);
    }

    public static double yield(final Bond bond, final Price price, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, Date settlement, final double accuracy) {
        return BondFunctions.yield(bond, price, dayCounter, compounding, frequency, settlement, accuracy, 100, 0.05);
    }

    public static double yield(final Bond bond, final Price price, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, Date settlement, final double accuracy,
            final int maxIterations) {
        return BondFunctions.yield(bond, price, dayCounter, compounding, frequency, settlement, accuracy, maxIterations, 0.05);
    }

    public static double duration(final Bond bond, final InterestRate yield) {
        return duration(bond, yield, Duration.Modified, new Date());
    }

    public static double duration(final Bond bond, final InterestRate yield, final Duration type) {
        return duration(bond, yield, type, new Date());
    }

    public static double duration(final Bond bond, final InterestRate yield, final Duration type, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.duration(bond.cashflows(), yield, type, false, settlement, settlement);
    }

    public static double duration(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Duration type, final Date settlement) {
        return duration(bond, new InterestRate(yield, dayCounter, compounding, frequency), type, settlement);
    }

    public static double duration(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return duration(bond, yield, dayCounter, compounding, frequency, Duration.Modified, new Date());
    }

    public static double duration(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Duration type) {
        return duration(bond, yield, dayCounter, compounding, frequency, type, new Date());
    }

    public static double convexity(final Bond bond, final InterestRate yield) {
        return convexity(bond, yield, new Date());
    }

    public static double convexity(final Bond bond, final InterestRate yield, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.convexity(bond.cashflows(), yield, false, settlement, settlement);
    }

    public static double convexity(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Date settlement) {
        return convexity(bond, new InterestRate(yield, dayCounter, compounding, frequency), settlement);
    }

    public static double convexity(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return convexity(bond, yield, dayCounter, compounding, frequency, new Date());
    }

    public static double basisPointValue(final Bond bond, final InterestRate yield) {
        return basisPointValue(bond, yield, new Date());
    }

    /**
     * Basis-point value (DV01). Mirrors C++ {@code BondFunctions::basisPointValue(bond, yield, settlement)}
     * (bondfunctions.cpp:440).
     */
    public static double basisPointValue(final Bond bond, final InterestRate yield, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.basisPointValue(bond.cashflows(), yield, false, settlement, settlement);
    }

    public static double basisPointValue(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Date settlement) {
        return basisPointValue(bond, new InterestRate(yield, dayCounter, compounding, frequency), settlement);
    }

    public static double basisPointValue(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return basisPointValue(bond, yield, dayCounter, compounding, frequency, new Date());
    }

    public static double yieldValueBasisPoint(final Bond bond, final InterestRate yield) {
        return yieldValueBasisPoint(bond, yield, new Date());
    }

    public static double yieldValueBasisPoint(final Bond bond, final InterestRate yield, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.yieldValueBasisPoint(bond.cashflows(), yield, false, settlement, settlement);
    }

    public static double yieldValueBasisPoint(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency, final Date settlement) {
        return yieldValueBasisPoint(bond, new InterestRate(yield, dayCounter, compounding, frequency), settlement);
    }

    public static double yieldValueBasisPoint(final Bond bond, final double yield, final DayCounter dayCounter,
            final Compounding compounding, final Frequency frequency) {
        return yieldValueBasisPoint(bond, yield, dayCounter, compounding, frequency, new Date());
    }

    /**
     * Clean price from a Z-spread. Mirrors C++
     * {@code BondFunctions::cleanPrice(bond, discount, zSpread, comp, freq, settlement)} (bondfunctions.cpp:488).
     */
    public static double cleanPrice(final Bond bond, final YieldTermStructure discount, final double zSpread,
            final Compounding compounding, final Frequency frequency, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        return dirtyPrice(bond, discount, zSpread, compounding, frequency, settlement) - bond.accruedAmount(settlement);
    }

    public static double cleanPrice(final Bond bond, final YieldTermStructure discount, final double zSpread,
            final Compounding compounding, final Frequency frequency) {
        return cleanPrice(bond, discount, zSpread, compounding, frequency, new Date());
    }

    //
    // Z-spread functions
    //

    /**
     * Dirty price from a Z-spread. Mirrors C++
     * {@code BondFunctions::dirtyPrice(bond, discount, zSpread, comp, freq, settlement)}.
     */
    public static double dirtyPrice(final Bond bond, final YieldTermStructure discount, final double zSpread,
            final Compounding compounding, final Frequency frequency, Date settlement) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        return CashFlows.npv(bond.cashflows(), discount, zSpread, compounding, frequency, false, settlement, null)
                * 100.0 / bond.notional(settlement);
    }

    public static double dirtyPrice(final Bond bond, final YieldTermStructure discount, final double zSpread,
            final Compounding compounding, final Frequency frequency) {
        return dirtyPrice(bond, discount, zSpread, compounding, frequency, new Date());
    }

    /**
     * Implied Z-spread from a bond price. Mirrors C++
     * {@code BondFunctions::zSpread(bond, price, discount, comp, freq, settlement, accuracy, maxIterations, guess)}
     * (bondfunctions.cpp:540-568): converts the supplied {@code price} to the dirty NPV on the bond's cashflows
     * ({@code price.amount() + accrued} if clean, then re-scaled by {@code notional/100}), and delegates the
     * root-finding to {@link CashFlows#zSpread}.
     *
     * <p>Phase 5e.5b-CFC-d-98.
     */
    public static double zSpread(final Bond bond, final Price price, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, Date settlement, final double accuracy,
            final int maxIterations, final double guess) {
        settlement = orSettlementDate(bond, settlement);
        checkTradable(bond, settlement);
        double dirty = price.amount();
        if ( price.type() == Price.Type.Clean ) {
            dirty += bond.accruedAmount(settlement);
        }
        // C++: dirty /= 100.0 / bond.notional(settlement);
        dirty /= 100.0 / bond.notional(settlement);

        return CashFlows.zSpread(bond.cashflows(), dirty, discount, compounding, frequency, false, settlement,
                settlement, accuracy, maxIterations, guess);
    }

    public static double zSpread(final Bond bond, final Price price, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency) {
        return zSpread(bond, price, discount, compounding, frequency, new Date(), 1.0e-10, 100, 0.0);
    }

    public static double zSpread(final Bond bond, final Price price, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, Date settlement, final double accuracy) {
        return zSpread(bond, price, discount, compounding, frequency, settlement, accuracy, 100, 0.0);
    }

    public static double zSpread(final Bond bond, final Price price, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, Date settlement, final double accuracy,
            final int maxIterations) {
        return zSpread(bond, price, discount, compounding, frequency, settlement, accuracy, maxIterations, 0.0);
    }

    /**
     * Convenience overload of
     * {@link #zSpread(Bond, Price, YieldTermStructure, Compounding, Frequency, Date, double, int, double)} with the C++
     * canonical defaults {@code (accuracy=1e-10, maxIterations=100, guess=0.0)}.
     */
    public static double zSpread(final Bond bond, final Price price, final YieldTermStructure discount,
            final Compounding compounding, final Frequency frequency, final Date settlement) {
        return zSpread(bond, price, discount, compounding, frequency, settlement, 1.0e-10, 100, 0.0);
    }
}
