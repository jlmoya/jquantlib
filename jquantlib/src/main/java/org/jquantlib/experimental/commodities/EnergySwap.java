/*
 Copyright (C) 2026 JQuantLib

 This source code is release under the BSD License.

 This file is part of JQuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://jquantlib.org/

 JQuantLib is free software: you can redistribute it and/or modify it
 under the terms of the JQuantLib license.

 JQuantLib is based on QuantLib. http://quantlib.org/
 When applicable, the original copyright notice follows this notice.
 */

/*
 Copyright (C) 2008 J. Erik Radmall
*/

package org.jquantlib.experimental.commodities;

import org.jquantlib.QL;
import org.jquantlib.cashflow.SimpleEvent;
import org.jquantlib.currencies.Currency;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Energy swap.
 * <p>
 * Java port of QuantLib v1.42.1 {@code energyswap.{hpp,cpp}}.
 * <p>
 * The pricing implementation ({@code performCalculations}) is delegated to subclasses ({@link EnergyVanillaSwap},
 * {@link EnergyBasisSwap}); the inherited {@link EnergyCommodity#calculateSecondaryCostAmounts} helper remains
 * available.
 */
public class EnergySwap extends EnergyCommodity {

    protected final Calendar calendar_;
    protected final Currency payCurrency_;
    protected final Currency receiveCurrency_;
    protected final List< PricingPeriod > pricingPeriods_;
    /** Map<Date, EnergyDailyPosition> populated by performCalculations(). */
    protected final TreeMap< Date, EnergyDailyPosition > dailyPositions_ = new TreeMap<>();
    /** Map<Date, CommodityCashFlow> populated by performCalculations(). */
    protected final TreeMap< Date, CommodityCashFlow > paymentCashFlows_ = new TreeMap<>();

    public EnergySwap(final Calendar calendar, final Currency payCurrency, final Currency receiveCurrency,
            final List< PricingPeriod > pricingPeriods, final CommodityType commodityType,
            final SecondaryCosts secondaryCosts) {
        super(commodityType, secondaryCosts);
        this.calendar_ = calendar;
        this.payCurrency_ = payCurrency;
        this.receiveCurrency_ = receiveCurrency;
        this.pricingPeriods_ = new ArrayList<>(pricingPeriods);
    }

    @Override
    public boolean isExpired() {
        if ( pricingPeriods_.isEmpty() ) {
            return true;
        }
        final Date paymentDate = pricingPeriods_.get(pricingPeriods_.size() - 1).paymentDate();
        return new SimpleEvent(paymentDate).hasOccurred(null, null);
    }

    public Calendar calendar() {
        return calendar_;
    }

    public Currency payCurrency() {
        return payCurrency_;
    }

    public Currency receiveCurrency() {
        return receiveCurrency_;
    }

    public List< PricingPeriod > pricingPeriods() {
        return pricingPeriods_;
    }

    /** With dates that the caller can change. */
    private static < T > Map< Date, T > copy(final Map< Date, T > byDate) {
        final Map< Date, T > copy = new TreeMap<>();
        byDate.forEach((date, value) -> copy.put(date.clone(), value));
        return copy;
    }

    public Map< Date, EnergyDailyPosition > dailyPositions() {
        return copy(dailyPositions_);
    }

    public Map< Date, CommodityCashFlow > paymentCashFlows() {
        return copy(paymentCashFlows_);
    }

    /** The commodity type of the first pricing period. */
    @Override
    public CommodityType commodityType() {
        QL.require(!pricingPeriods_.isEmpty(), "no pricing periods");
        return pricingPeriods_.get(0).quantity().commodityType();
    }

    @Override
    public Quantity quantity() {
        if ( pricingPeriods_.isEmpty() ) {
            throw new LibraryException("no pricing periods");
        }
        double totalQuantityAmount = 0;
        for ( final PricingPeriod pp : pricingPeriods_ ) {
            totalQuantityAmount += pp.quantity().amount();
        }
        return new Quantity(pricingPeriods_.get(0).quantity().commodityType(),
                pricingPeriods_.get(0).quantity().unitOfMeasure(), totalQuantityAmount);
    }
}
