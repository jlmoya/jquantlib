/*
 Copyright (C) 2026 Jose Moya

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

/*
 Copyright (C) 2026 Kyrylo Protsenko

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

package org.jquantlib.experimental.fx;

import java.util.List;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.currencies.Currency;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.quotes.Quote;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.util.DataFormatters;

/**
 * Discounting engine for mark-to-market cross-currency basis swaps.
 * <p>
 * Each leg is discounted on the curve of its own currency and converted to the domestic currency at the FX spot rate.
 * The FX-linked cash flows of the resettable leg are priced as copies, with a {@link DiscountingFxResetPricer} made of
 * the market data of the engine, so that those of the swap do not change. A future reset is projected to its value
 * date; the rate of a past one comes from {@link org.jquantlib.currencies.ExchangeRateManager}.
 * <p>
 * C++: {@code DiscountingMtMCrossCurrencyBasisSwapEngine}, v1.44.1
 * {@code ql/experimental/fx/discountingmtmcrosscurrencybasisswapengine.{hpp,cpp}}.
 *
 * @author Jose Moya
 * @category pricingengines
 */
public class DiscountingMtMCrossCurrencyBasisSwapEngine extends MtMCrossCurrencyBasisSwap.EngineImpl {

    private final Currency domesticCcy;
    private final Handle< YieldTermStructure > domesticCcyDiscountCurve;
    private final Currency foreignCcy;
    private final Handle< YieldTermStructure > foreignCcyDiscountCurve;
    private final Handle< Quote > spotFX;
    private final Boolean includeSettlementDateFlows;
    private final Date settlementDate;
    private final Date npvDate;
    private final Date spotFXSettleDate;

    //
    // public constructors
    //

    public DiscountingMtMCrossCurrencyBasisSwapEngine(final Currency domesticCcy,
            final Handle< YieldTermStructure > domesticCcyDiscountCurve, final Currency foreignCcy,
            final Handle< YieldTermStructure > foreignCcyDiscountCurve, final Handle< Quote > spotFX) {
        this(domesticCcy, domesticCcyDiscountCurve, foreignCcy, foreignCcyDiscountCurve, spotFX, null);
    }

    public DiscountingMtMCrossCurrencyBasisSwapEngine(final Currency domesticCcy,
            final Handle< YieldTermStructure > domesticCcyDiscountCurve, final Currency foreignCcy,
            final Handle< YieldTermStructure > foreignCcyDiscountCurve, final Handle< Quote > spotFX,
            final Boolean includeSettlementDateFlows) {
        this(domesticCcy, domesticCcyDiscountCurve, foreignCcy, foreignCcyDiscountCurve, spotFX,
                includeSettlementDateFlows, new Date());
    }

    public DiscountingMtMCrossCurrencyBasisSwapEngine(final Currency domesticCcy,
            final Handle< YieldTermStructure > domesticCcyDiscountCurve, final Currency foreignCcy,
            final Handle< YieldTermStructure > foreignCcyDiscountCurve, final Handle< Quote > spotFX,
            final Boolean includeSettlementDateFlows, final Date settlementDate) {
        this(domesticCcy, domesticCcyDiscountCurve, foreignCcy, foreignCcyDiscountCurve, spotFX,
                includeSettlementDateFlows, settlementDate, new Date());
    }

    public DiscountingMtMCrossCurrencyBasisSwapEngine(final Currency domesticCcy,
            final Handle< YieldTermStructure > domesticCcyDiscountCurve, final Currency foreignCcy,
            final Handle< YieldTermStructure > foreignCcyDiscountCurve, final Handle< Quote > spotFX,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) {
        this(domesticCcy, domesticCcyDiscountCurve, foreignCcy, foreignCcyDiscountCurve, spotFX,
                includeSettlementDateFlows, settlementDate, npvDate, new Date());
    }

    /**
     * @param domesticCcy                currency of the NPV
     * @param domesticCcyDiscountCurve   discount curve for the cash flows in the domestic currency
     * @param foreignCcy                 foreign currency
     * @param foreignCcyDiscountCurve    discount curve for the cash flows in the foreign currency
     * @param spotFX                     units of the domestic currency per unit of the foreign one
     * @param includeSettlementDateFlows whether cash flows on the settlement date count; null for
     *                                   {@link Settings#includeReferenceDateEvents()}
     * @param settlementDate             the null date for the reference date of the curves
     * @param npvDate                    date to which the NPV is discounted; the null date for the reference date of
     *                                   the curves
     * @param spotFXSettleDate           settlement date of the spot rate; the null date for the one that follows from
     *                                   the evaluation date and the reset convention of the swap, or for the reference
     *                                   date of the curves if that convention has no calendar
     */
    public DiscountingMtMCrossCurrencyBasisSwapEngine(final Currency domesticCcy,
            final Handle< YieldTermStructure > domesticCcyDiscountCurve, final Currency foreignCcy,
            final Handle< YieldTermStructure > foreignCcyDiscountCurve, final Handle< Quote > spotFX,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate,
            final Date spotFXSettleDate) {
        this.domesticCcy = domesticCcy;
        this.domesticCcyDiscountCurve = domesticCcyDiscountCurve;
        this.foreignCcy = foreignCcy;
        this.foreignCcyDiscountCurve = foreignCcyDiscountCurve;
        this.spotFX = spotFX;
        this.includeSettlementDateFlows = includeSettlementDateFlows;
        this.settlementDate = settlementDate.clone();
        this.npvDate = npvDate.clone();
        this.spotFXSettleDate = spotFXSettleDate.clone();

        domesticCcyDiscountCurve.addObserver(this);
        foreignCcyDiscountCurve.addObserver(this);
        spotFX.addObserver(this);
    }

    //
    // public methods
    //

    public Handle< YieldTermStructure > domesticCcyDiscountCurve() {
        return domesticCcyDiscountCurve;
    }

    public Handle< YieldTermStructure > foreignCcyDiscountCurve() {
        return foreignCcyDiscountCurve;
    }

    public Currency domesticCurrency() {
        return domesticCcy;
    }

    public Currency foreignCurrency() {
        return foreignCcy;
    }

    public Handle< Quote > spotFX() {
        return spotFX;
    }

    //
    // overrides GenericEngine
    //

    @Override
    public void calculate() /* @ReadOnly */ {
        QL.require(!domesticCcyDiscountCurve.empty() && !foreignCcyDiscountCurve.empty(),
                "Discounting term structure handle is empty.");
        QL.require(!spotFX.empty(), "FX spot quote handle is empty.");
        final YieldTermStructure domesticCurve = domesticCcyDiscountCurve.currentLink();
        final YieldTermStructure foreignCurve = foreignCcyDiscountCurve.currentLink();
        final Date referenceDate = domesticCurve.referenceDate();
        QL.require(referenceDate.equals(foreignCurve.referenceDate()),
                "Term structures should have the same reference date.");

        final MtMCrossCurrencyBasisSwap.ArgumentsImpl a = (MtMCrossCurrencyBasisSwap.ArgumentsImpl) arguments_;
        final MtMCrossCurrencyBasisSwap.ResultsImpl r = (MtMCrossCurrencyBasisSwap.ResultsImpl) results_;

        final Date settlement = settlementDate.isNull() ? referenceDate : settlementDate;
        requireNotBefore("Settlement date", settlement, referenceDate);
        final Date valuationDate = npvDate.isNull() ? referenceDate : npvDate;
        requireNotBefore("NPV date", valuationDate, referenceDate);
        final Date fxSettlement = !spotFXSettleDate.isNull() ? spotFXSettleDate
                : a.fxResetFixingCalendar.empty() ? referenceDate
                : new FxResetConvention(a.fxResetFixingDays, a.fxResetFixingCalendar)
                        .valueDate(new Settings().evaluationDate());
        requireNotBefore("FX settlement date", fxSettlement, referenceDate);

        final double domesticFxSettlementDiscount = domesticCurve.discount(fxSettlement);
        final double foreignFxSettlementDiscount = foreignCurve.discount(fxSettlement);
        DiscountingFxResetPricer.requireDiscount(foreignFxSettlementDiscount, foreignCcy, fxSettlement);
        final double referenceDateFx =
                spotFX.currentLink().value() * domesticFxSettlementDiscount / foreignFxSettlementDiscount;

        final double domesticValuationDiscount = domesticCurve.discount(valuationDate);
        final double foreignValuationDiscount = foreignCurve.discount(valuationDate);
        DiscountingFxResetPricer.requireDiscount(domesticValuationDiscount, domesticCcy, valuationDate);
        final double valuationDateFx = referenceDateFx * foreignValuationDiscount / domesticValuationDiscount;

        final int numLegs = a.legs.size();
        final boolean includeReferenceDateFlows = includeSettlementDateFlows != null ? includeSettlementDateFlows
                : new Settings().includeReferenceDateEvents();

        r.value = 0.0;
        r.errorEstimate = Constants.NULL_REAL;
        r.valuationDate = valuationDate.clone();
        r.npvDateDiscount = domesticValuationDiscount;
        r.legNPV = new double[numLegs];
        r.legBPS = new double[numLegs];
        r.startDiscounts = new double[numLegs];
        r.endDiscounts = new double[numLegs];
        r.inCcyLegNPV = new double[numLegs];
        r.inCcyLegBPS = new double[numLegs];
        r.npvDateDiscounts = new double[numLegs];
        r.fxResetRates = new double[0];
        r.fxResetNotionals = new double[0];

        final CashFlows cashFlows = CashFlows.getInstance();
        for ( int legNo = 0; legNo < numLegs; ++legNo ) {
            try {
                final Currency currency = a.currencies.get(legNo);
                final boolean isDomestic = currency.equals(domesticCcy);
                if ( !(isDomestic || currency.equals(foreignCcy)) ) {
                    throw new LibraryException("leg ccy (" + currency + ") must be domesticCcy (" + domesticCcy
                            + ") or foreignCcy (" + foreignCcy + ")");
                }
                final YieldTermStructure legCurve = isDomestic ? domesticCurve : foreignCurve;
                final Leg leg = a.legs.get(legNo);
                r.npvDateDiscounts[legNo] = legCurve.discount(valuationDate);

                final double[] npvbps;
                if ( legNo == a.resettingLegIndex ) {
                    final FxResetPricer pricer = new DiscountingFxResetPricer(a.currencies.get(a.constantLegIndex),
                            currency, isDomestic ? foreignCcyDiscountCurve : domesticCcyDiscountCurve,
                            isDomestic ? domesticCcyDiscountCurve : foreignCcyDiscountCurve, spotFX, isDomestic,
                            fxSettlement);
                    final Leg copy = copyWithFxResetPricer(leg, pricer);
                    final List< FxResetCoupon > coupons = copy.stream()
                            .filter(FxResetCoupon.class::isInstance)
                            .map(FxResetCoupon.class::cast)
                            .filter(coupon -> !coupon.hasOccurred(settlement, includeReferenceDateFlows))
                            .toList();
                    r.fxResetRates = coupons.stream().mapToDouble(c -> pricer.fxRate(c.fxReset())).toArray();
                    r.fxResetNotionals = coupons.stream().mapToDouble(FxResetCoupon::nominal).toArray();
                    npvbps = CashFlows.npvbps(copy, legCurve, includeReferenceDateFlows, settlement, valuationDate);
                    // the copies are not needed any more, so that they should not observe the coupons of the swap
                    copy.forEach(CashFlow::unregisterWithAll);
                } else {
                    npvbps = CashFlows.npvbps(leg, legCurve, includeReferenceDateFlows, settlement, valuationDate);
                }

                r.inCcyLegNPV[legNo] = npvbps[0] * a.payer[legNo];
                r.inCcyLegBPS[legNo] = npvbps[1] * a.payer[legNo];
                r.legNPV[legNo] = isDomestic ? r.inCcyLegNPV[legNo] : r.inCcyLegNPV[legNo] * valuationDateFx;
                r.legBPS[legNo] = isDomestic ? r.inCcyLegBPS[legNo] : r.inCcyLegBPS[legNo] * valuationDateFx;

                final Date startDate = cashFlows.startDate(leg);
                r.startDiscounts[legNo] =
                        startDate.ge(referenceDate) ? legCurve.discount(startDate) : Constants.NULL_REAL;
                final Date maturityDate = cashFlows.maturityDate(leg);
                r.endDiscounts[legNo] =
                        maturityDate.ge(referenceDate) ? legCurve.discount(maturityDate) : Constants.NULL_REAL;
                r.value += r.legNPV[legNo];
            } catch ( final RuntimeException e ) {
                throw new LibraryException(DataFormatters.ordinal(legNo + 1) + " leg: " + e.getMessage(), e);
            }
        }
    }

    //
    // private methods
    //

    private static void requireNotBefore(final String what, final Date date, final Date referenceDate) {
        if ( !(date.ge(referenceDate)) ) {
            throw new LibraryException(what + " (" + date + ") cannot be before discount curve reference date ("
                    + referenceDate + ")");
        }
    }

    private static Leg copyWithFxResetPricer(final Leg leg, final FxResetPricer pricer) {
        final Leg copy = new Leg(leg.size());
        for ( final CashFlow cf : leg ) {
            if ( cf instanceof final FxResetCoupon coupon ) {
                copy.add(new FxResetCoupon(coupon.underlying(), coupon.constantLegNotional(), coupon.fxReset()));
            } else if ( cf instanceof final FxResetNotionalExchange exchange ) {
                copy.add(new FxResetNotionalExchange(exchange.date(), exchange.constantLegNotional(),
                        exchange.previousReset(), exchange.currentReset()));
            } else {
                copy.add(cf);
            }
        }
        FxResetPricer.setFxResetPricer(copy, pricer);
        return copy;
    }
}
