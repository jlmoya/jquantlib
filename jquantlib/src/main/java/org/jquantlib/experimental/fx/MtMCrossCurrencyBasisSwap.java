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

import org.jquantlib.QL;
import org.jquantlib.cashflow.CashFlow;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.FloatingRateCoupon;
import org.jquantlib.cashflow.IborLeg;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.cashflow.OvernightLeg;
import org.jquantlib.cashflow.RateAveraging;
import org.jquantlib.cashflow.StubIndexSelection;
import org.jquantlib.currencies.Currency;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.indexes.OvernightIndex;
import org.jquantlib.instruments.CrossCurrencySwap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Schedule;

/**
 * Mark-to-market cross-currency basis swap.
 * <p>
 * The notional of one leg, the resettable one, is reset for each coupon period to track the FX rate. The other leg
 * keeps a constant notional, exchanged at inception and at maturity. Each reset has a fixing date, on which the FX rate
 * is observed, and a value date at the start of the accrual period.
 * <p>
 * The legs are identified by their role in the FX pair, as in
 * {@link org.jquantlib.experimental.termstructures.MtMCrossCurrencyBasisSwapRateHelper}: the first one is in the base
 * currency, the second one in the quote currency. The resettable leg consists of {@link FxResetCoupon} and of
 * {@link FxResetNotionalExchange}: the first notional at inception, the difference at each reset and the last notional
 * at maturity.
 * <p>
 * An engine that understands such legs, see {@link DiscountingMtMCrossCurrencyBasisSwapEngine}, gives the FX rates to
 * copies of these cash flows. To ask the cash flows of the swap themselves, give them a pricer first with
 * {@link FxResetPricer#setFxResetPricer(Leg, FxResetPricer)}. If the fixing date of a reset is past, its rate must be
 * known to {@link org.jquantlib.currencies.ExchangeRateManager}.
 * <p>
 * C++: {@code MtMCrossCurrencyBasisSwap}, v1.44.1 {@code ql/experimental/fx/mtmcrosscurrencybasisswap.{hpp,cpp}}.
 *
 * @author Jose Moya
 * @category instruments
 */
public class MtMCrossCurrencyBasisSwap extends CrossCurrencySwap {

    private static final double BASIS_POINT = 1.0e-4;

    public enum Type {
        PayFxBaseCurrency, ReceiveFxBaseCurrency
    }

    /** What one leg is made of. The arguments from {@code compoundSpread} on are for overnight legs only. */
    private record Side(double nominal, Currency currency, Schedule schedule, IborIndex index, double spread,
            double gearing, StubIndexSelection stubIndexSelection, int paymentLag,
            BusinessDayConvention paymentConvention, boolean compoundSpread, int lookbackDays,
            boolean observationShift, int lockoutDays, RateAveraging.Type averagingMethod) {
    }

    private final Type type;
    private final Side base;
    private final Side quote;
    private final boolean isFxBaseCurrencyLegResettable;
    private final FxResetConvention fxResetConvention;
    private final Boolean useIndexedCoupons;
    private final boolean telescopicValueDates;

    private double fairFxBaseSpread;
    private double fairFxQuoteSpread;
    private double[] fxResetRates = new double[0];
    private double[] fxResetNotionals = new double[0];

    //
    // public constructors
    //

    /**
     * The payment lags are those of the coupons. The first and the last notional are exchanged on the effective and on
     * the maturity date, adjusted with the payment convention of the leg; the others on the value date of their reset.
     *
     * @param type                      pays or receives the leg in the base currency
     * @param isFxBaseCurrencyLegResettable whether the leg in the base currency is the resettable one
     * @param fxResetFixingDays         days from the fixing of an FX rate to the start of the accrual period
     * @param fxResetFixingCalendar     calendar of these days. If there are any, the empty calendar stands for that of
     *                                  the schedule of the resettable leg
     * @param fxBasePaymentLag          payment lag of the coupons in the base currency
     * @param fxQuotePaymentLag         payment lag of the coupons in the quote currency
     * @param fxBasePaymentConvention   for the coupons and the notional exchanges in the base currency
     * @param fxQuotePaymentConvention  for the coupons and the notional exchanges in the quote currency
     * @param fxBaseCompoundSpread      whether the spread is compounded daily; this and the next four arguments are for
     *                                  an overnight leg only
     * @param fxBaseLookbackDays        {@link Constants#NULL_NATURAL} for none
     * @param telescopicValueDates      for overnight legs
     * @param useIndexedCoupons         of both legs; null for the global setting of
     *                                  {@link org.jquantlib.cashflow.IborCoupon}
     * @param fxBaseStubIndexSelection  the indexes of irregular coupons in the base currency, if that is an Ibor leg;
     *                                  the empty selection takes the index of the leg
     * @param fxQuoteStubIndexSelection the same for the quote currency
     */
    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays, final RateAveraging.Type fxBaseAveragingMethod,
            final boolean fxQuoteCompoundSpread, final int fxQuoteLookbackDays, final boolean fxQuoteObservationShift,
            final int fxQuoteLockoutDays, final RateAveraging.Type fxQuoteAveragingMethod,
            final boolean telescopicValueDates, final Boolean useIndexedCoupons,
            final StubIndexSelection fxBaseStubIndexSelection, final StubIndexSelection fxQuoteStubIndexSelection) {
        super(2);
        this.type = type;
        this.base = new Side(fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxBaseStubIndexSelection, fxBasePaymentLag, fxBasePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, fxBaseAveragingMethod);
        this.quote = new Side(fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread,
                fxQuoteGearing, fxQuoteStubIndexSelection, fxQuotePaymentLag, fxQuotePaymentConvention,
                fxQuoteCompoundSpread, fxQuoteLookbackDays, fxQuoteObservationShift, fxQuoteLockoutDays,
                fxQuoteAveragingMethod);
        this.isFxBaseCurrencyLegResettable = isFxBaseCurrencyLegResettable;
        this.fxResetConvention = new FxResetConvention(fxResetFixingDays,
                fxResetFixingDays != 0 && fxResetFixingCalendar.empty() ? resettingSide().schedule().calendar()
                        : fxResetFixingCalendar);
        this.useIndexedCoupons = useIndexedCoupons;
        this.telescopicValueDates = telescopicValueDates;

        fxBaseIndex.addObserver(this);
        fxQuoteIndex.addObserver(this);
        initialize();
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, 0);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, new Calendar());
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, 0);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag, 0);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, BusinessDayConvention.Following);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, BusinessDayConvention.Following);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, false);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                Constants.NULL_NATURAL);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, false);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, 0);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, RateAveraging.Type.Compound);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays, final RateAveraging.Type fxBaseAveragingMethod) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, fxBaseAveragingMethod, false);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays, final RateAveraging.Type fxBaseAveragingMethod,
            final boolean fxQuoteCompoundSpread) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, fxBaseAveragingMethod,
                fxQuoteCompoundSpread, Constants.NULL_NATURAL);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays, final RateAveraging.Type fxBaseAveragingMethod,
            final boolean fxQuoteCompoundSpread, final int fxQuoteLookbackDays) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, fxBaseAveragingMethod,
                fxQuoteCompoundSpread, fxQuoteLookbackDays, false);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays, final RateAveraging.Type fxBaseAveragingMethod,
            final boolean fxQuoteCompoundSpread, final int fxQuoteLookbackDays, final boolean fxQuoteObservationShift) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, fxBaseAveragingMethod,
                fxQuoteCompoundSpread, fxQuoteLookbackDays, fxQuoteObservationShift, 0);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays, final RateAveraging.Type fxBaseAveragingMethod,
            final boolean fxQuoteCompoundSpread, final int fxQuoteLookbackDays, final boolean fxQuoteObservationShift,
            final int fxQuoteLockoutDays) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, fxBaseAveragingMethod,
                fxQuoteCompoundSpread, fxQuoteLookbackDays, fxQuoteObservationShift, fxQuoteLockoutDays,
                RateAveraging.Type.Compound);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays, final RateAveraging.Type fxBaseAveragingMethod,
            final boolean fxQuoteCompoundSpread, final int fxQuoteLookbackDays, final boolean fxQuoteObservationShift,
            final int fxQuoteLockoutDays, final RateAveraging.Type fxQuoteAveragingMethod) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, fxBaseAveragingMethod,
                fxQuoteCompoundSpread, fxQuoteLookbackDays, fxQuoteObservationShift, fxQuoteLockoutDays,
                fxQuoteAveragingMethod, false);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays, final RateAveraging.Type fxBaseAveragingMethod,
            final boolean fxQuoteCompoundSpread, final int fxQuoteLookbackDays, final boolean fxQuoteObservationShift,
            final int fxQuoteLockoutDays, final RateAveraging.Type fxQuoteAveragingMethod,
            final boolean telescopicValueDates) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, fxBaseAveragingMethod,
                fxQuoteCompoundSpread, fxQuoteLookbackDays, fxQuoteObservationShift, fxQuoteLockoutDays,
                fxQuoteAveragingMethod, telescopicValueDates, null);
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays, final RateAveraging.Type fxBaseAveragingMethod,
            final boolean fxQuoteCompoundSpread, final int fxQuoteLookbackDays, final boolean fxQuoteObservationShift,
            final int fxQuoteLockoutDays, final RateAveraging.Type fxQuoteAveragingMethod,
            final boolean telescopicValueDates, final Boolean useIndexedCoupons) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, fxBaseAveragingMethod,
                fxQuoteCompoundSpread, fxQuoteLookbackDays, fxQuoteObservationShift, fxQuoteLockoutDays,
                fxQuoteAveragingMethod, telescopicValueDates, useIndexedCoupons, new StubIndexSelection());
    }

    public MtMCrossCurrencyBasisSwap(final Type type, final double fxBaseNominal, final Currency fxBaseCurrency,
            final Schedule fxBaseSchedule, final IborIndex fxBaseIndex, final double fxBaseSpread,
            final double fxBaseGearing, final double fxQuoteNominal, final Currency fxQuoteCurrency,
            final Schedule fxQuoteSchedule, final IborIndex fxQuoteIndex, final double fxQuoteSpread,
            final double fxQuoteGearing, final boolean isFxBaseCurrencyLegResettable, final int fxResetFixingDays,
            final Calendar fxResetFixingCalendar, final int fxBasePaymentLag, final int fxQuotePaymentLag,
            final BusinessDayConvention fxBasePaymentConvention, final BusinessDayConvention fxQuotePaymentConvention,
            final boolean fxBaseCompoundSpread, final int fxBaseLookbackDays, final boolean fxBaseObservationShift,
            final int fxBaseLockoutDays, final RateAveraging.Type fxBaseAveragingMethod,
            final boolean fxQuoteCompoundSpread, final int fxQuoteLookbackDays, final boolean fxQuoteObservationShift,
            final int fxQuoteLockoutDays, final RateAveraging.Type fxQuoteAveragingMethod,
            final boolean telescopicValueDates, final Boolean useIndexedCoupons,
            final StubIndexSelection fxBaseStubIndexSelection) {
        this(type, fxBaseNominal, fxBaseCurrency, fxBaseSchedule, fxBaseIndex, fxBaseSpread, fxBaseGearing,
                fxQuoteNominal, fxQuoteCurrency, fxQuoteSchedule, fxQuoteIndex, fxQuoteSpread, fxQuoteGearing,
                isFxBaseCurrencyLegResettable, fxResetFixingDays, fxResetFixingCalendar, fxBasePaymentLag,
                fxQuotePaymentLag, fxBasePaymentConvention, fxQuotePaymentConvention, fxBaseCompoundSpread,
                fxBaseLookbackDays, fxBaseObservationShift, fxBaseLockoutDays, fxBaseAveragingMethod,
                fxQuoteCompoundSpread, fxQuoteLookbackDays, fxQuoteObservationShift, fxQuoteLockoutDays,
                fxQuoteAveragingMethod, telescopicValueDates, useIndexedCoupons, fxBaseStubIndexSelection,
                new StubIndexSelection());
    }

    //
    // private methods
    //

    private Side paySide() {
        return paysFxBaseCurrency() ? base : quote;
    }

    private Side recSide() {
        return paysFxBaseCurrency() ? quote : base;
    }

    private Side resettingSide() {
        return isFxBaseCurrencyLegResettable ? base : quote;
    }

    private Side constantSide() {
        return isFxBaseCurrencyLegResettable ? quote : base;
    }

    private Leg buildLeg(final Side side) {
        if ( side.index() instanceof final OvernightIndex overnightIndex ) {
            return new OvernightLeg(side.schedule(), overnightIndex)
                    .withNotionals(side.nominal())
                    .withSpreads(side.spread())
                    .withGearings(side.gearing())
                    .withPaymentAdjustment(side.paymentConvention())
                    .withPaymentCalendar(side.schedule().calendar())
                    .withPaymentLag(side.paymentLag())
                    .compoundingSpreadDaily(side.compoundSpread())
                    .withLookbackDays(side.lookbackDays())
                    .withObservationShift(side.observationShift())
                    .withLockoutDays(side.lockoutDays())
                    .withAveragingMethod(side.averagingMethod())
                    .withTelescopicValueDates(telescopicValueDates)
                    .leg();
        }
        return new IborLeg(side.schedule(), side.index())
                .withNotionals(side.nominal())
                .withSpreads(side.spread())
                .withGearings(side.gearing())
                .withPaymentAdjustment(side.paymentConvention())
                .withPaymentCalendar(side.schedule().calendar())
                .withPaymentLag(side.paymentLag())
                .withIndexedCoupons(useIndexedCoupons)
                .withStubIndexSelection(side.stubIndexSelection())
                .Leg();
    }

    private void initialize() {
        final Leg baseLeg = buildLeg(base);
        setLeg(0, baseLeg);
        payer[0] = paysFxBaseCurrency() ? -1.0 : +1.0;
        currencies.set(0, base.currency());

        final Leg quoteLeg = buildLeg(quote);
        setLeg(1, quoteLeg);
        payer[1] = -payer[0];
        currencies.set(1, quote.currency());

        final CashFlows cf = CashFlows.getInstance();
        final Date earliestDate = Date.min(cf.startDate(baseLeg), cf.startDate(quoteLeg));
        final Date maturityDate = Date.max(cf.maturityDate(baseLeg), cf.maturityDate(quoteLeg));

        QL.require(constantLegNotional() != Constants.NULL_REAL, "Constant leg notional cannot be null");
        QL.require(constantLegNotional() != 0.0, "Constant leg notional cannot be zero");

        setLeg(resettingLegIndex(), resettingLeg(legs.get(resettingLegIndex()), earliestDate, maturityDate));
        final Side constant = constantSide();
        addNotionalExchangesToLeg(legs.get(constantLegIndex()), constant.schedule().calendar(), earliestDate,
                maturityDate, constant.paymentConvention(), constant.nominal());

        for ( final Leg leg : legs ) {
            for ( final CashFlow item : leg ) {
                item.addObserver(this);
            }
        }
    }

    /**
     * The coupons of a leg with FX resets, and the exchanges of a mark-to-market leg. An interim exchange sets the new
     * notional at the value date of the reset; the payment lag of the coupons does not apply to it.
     */
    private Leg resettingLeg(final Leg coupons, final Date earliestDate, final Date maturityDate) {
        final BusinessDayConvention paymentConvention = resettingSide().paymentConvention();
        final Calendar paymentCalendar = resettingSide().schedule().calendar();
        final Leg leg = new Leg(2 * coupons.size() + 1);
        FxReset previousReset = null;
        for ( final CashFlow item : coupons ) {
            QL.require(item instanceof FloatingRateCoupon, "unexpected non-coupon cash flow on the resettable leg");
            final FloatingRateCoupon coupon = (FloatingRateCoupon) item;
            final FxReset reset = fxResetConvention.reset(coupon.accrualStartDate());
            final Date exchangeDate = previousReset != null ? reset.valueDate()
                    : paymentCalendar.adjust(earliestDate, paymentConvention);
            leg.add(new FxResetNotionalExchange(exchangeDate, constantLegNotional(), previousReset, reset));
            leg.add(new FxResetCoupon(coupon, constantLegNotional(), reset));
            previousReset = reset;
        }
        leg.add(new FxResetNotionalExchange(paymentCalendar.adjust(maturityDate, paymentConvention),
                constantLegNotional(), previousReset, null));
        sortLegByDate(leg);
        return leg;
    }

    //
    // public methods
    //

    public Type type() {
        return type;
    }

    public boolean paysFxBaseCurrency() {
        return type == Type.PayFxBaseCurrency;
    }

    public double fxBaseNominal() {
        return base.nominal();
    }

    public Currency fxBaseCurrency() {
        return base.currency();
    }

    public Schedule fxBaseSchedule() {
        return base.schedule();
    }

    public IborIndex fxBaseIndex() {
        return base.index();
    }

    public double fxBaseSpread() {
        return base.spread();
    }

    public double fxBaseGearing() {
        return base.gearing();
    }

    public StubIndexSelection fxBaseStubIndexSelection() {
        return base.stubIndexSelection();
    }

    public BusinessDayConvention fxBasePaymentConvention() {
        return base.paymentConvention();
    }

    public double fxQuoteNominal() {
        return quote.nominal();
    }

    public Currency fxQuoteCurrency() {
        return quote.currency();
    }

    public Schedule fxQuoteSchedule() {
        return quote.schedule();
    }

    public IborIndex fxQuoteIndex() {
        return quote.index();
    }

    public double fxQuoteSpread() {
        return quote.spread();
    }

    public double fxQuoteGearing() {
        return quote.gearing();
    }

    public StubIndexSelection fxQuoteStubIndexSelection() {
        return quote.stubIndexSelection();
    }

    public BusinessDayConvention fxQuotePaymentConvention() {
        return quote.paymentConvention();
    }

    public double payNominal() {
        return paySide().nominal();
    }

    public Currency payCurrency() {
        return paySide().currency();
    }

    public Schedule paySchedule() {
        return paySide().schedule();
    }

    public IborIndex payIndex() {
        return paySide().index();
    }

    public double paySpread() {
        return paySide().spread();
    }

    public double payGearing() {
        return paySide().gearing();
    }

    public double recNominal() {
        return recSide().nominal();
    }

    public Currency recCurrency() {
        return recSide().currency();
    }

    public Schedule recSchedule() {
        return recSide().schedule();
    }

    public IborIndex recIndex() {
        return recSide().index();
    }

    public double recSpread() {
        return recSide().spread();
    }

    public double recGearing() {
        return recSide().gearing();
    }

    public boolean isFxBaseCurrencyLegResettable() {
        return isFxBaseCurrencyLegResettable;
    }

    public int resettingLegIndex() {
        return isFxBaseCurrencyLegResettable ? 0 : 1;
    }

    public int constantLegIndex() {
        return isFxBaseCurrencyLegResettable ? 1 : 0;
    }

    public Leg resettingLeg() {
        return legs.get(resettingLegIndex());
    }

    public Leg constantLeg() {
        return legs.get(constantLegIndex());
    }

    /** Notional of the constant leg, in its own currency. */
    public double constantLegNotional() {
        return constantSide().nominal();
    }

    public int fxResetFixingDays() {
        return fxResetConvention.fixingDays();
    }

    public Calendar fxResetFixingCalendar() {
        return fxResetConvention.fixingCalendar();
    }

    /** The FX rates of the coupons of the resettable leg that have not occurred, in the order of that leg. */
    public double[] fxResetRates() {
        calculate();
        return fxResetRates.clone();
    }

    /** The notionals of the coupons of the resettable leg that have not occurred, in the currency of that leg. */
    public double[] fxResetNotionals() {
        calculate();
        return fxResetNotionals.clone();
    }

    public double fairFxBaseSpread() {
        calculate();
        QL.require(fairFxBaseSpread != Constants.NULL_REAL, "Fair FX-base spread is not available");
        return fairFxBaseSpread;
    }

    public double fairFxQuoteSpread() {
        calculate();
        QL.require(fairFxQuoteSpread != Constants.NULL_REAL, "Fair FX-quote spread is not available");
        return fairFxQuoteSpread;
    }

    public double fairPaySpread() {
        return paysFxBaseCurrency() ? fairFxBaseSpread() : fairFxQuoteSpread();
    }

    public double fairRecSpread() {
        return paysFxBaseCurrency() ? fairFxQuoteSpread() : fairFxBaseSpread();
    }

    //
    // overrides CrossCurrencySwap
    //

    @Override
    public void setupArguments(final PricingEngine.Arguments args) /* @ReadOnly */ {
        super.setupArguments(args);
        QL.require(args instanceof MtMCrossCurrencyBasisSwap.ArgumentsImpl, "wrong argument type");
        final MtMCrossCurrencyBasisSwap.ArgumentsImpl a = (MtMCrossCurrencyBasisSwap.ArgumentsImpl) args;
        a.resettingLegIndex = resettingLegIndex();
        a.constantLegIndex = constantLegIndex();
        a.fxResetFixingDays = fxResetConvention.fixingDays();
        a.fxResetFixingCalendar = fxResetConvention.fixingCalendar();
        a.fxBaseSpread = base.spread();
        a.fxQuoteSpread = quote.spread();
    }

    @Override
    public void fetchResults(final PricingEngine.Results r) /* @ReadOnly */ {
        super.fetchResults(r);

        if ( r instanceof final MtMCrossCurrencyBasisSwap.ResultsImpl results ) {
            fairFxBaseSpread = results.fairFxBaseSpread;
            fairFxQuoteSpread = results.fairFxQuoteSpread;
            fxResetRates = results.fxResetRates.clone();
            fxResetNotionals = results.fxResetNotionals.clone();
        } else {
            clearResults();
        }

        if ( fairFxBaseSpread == Constants.NULL_REAL && legBPS[0] != Constants.NULL_REAL ) {
            QL.require(legBPS[0] != 0.0, "cannot calculate fair FX-base spread: null leg BPS");
            fairFxBaseSpread = base.spread() - NPV / (legBPS[0] / BASIS_POINT);
        }
        if ( fairFxQuoteSpread == Constants.NULL_REAL && legBPS[1] != Constants.NULL_REAL ) {
            QL.require(legBPS[1] != 0.0, "cannot calculate fair FX-quote spread: null leg BPS");
            fairFxQuoteSpread = quote.spread() - NPV / (legBPS[1] / BASIS_POINT);
        }
    }

    @Override
    protected void setupExpired() /* @ReadOnly */ {
        super.setupExpired();
        clearResults();
    }

    private void clearResults() {
        fairFxBaseSpread = Constants.NULL_REAL;
        fairFxQuoteSpread = Constants.NULL_REAL;
        fxResetRates = new double[0];
        fxResetNotionals = new double[0];
    }

    //
    // inner interfaces
    //

    public interface Arguments extends CrossCurrencySwap.Arguments { /* marking interface */
    }

    public interface Results extends CrossCurrencySwap.Results { /* marking interface */
    }

    //
    // inner classes
    //

    static public class ArgumentsImpl extends CrossCurrencySwap.ArgumentsImpl
            implements MtMCrossCurrencyBasisSwap.Arguments {

        public int resettingLegIndex = Constants.NULL_NATURAL;
        /** index of the leg whose notional is converted at each reset */
        public int constantLegIndex = Constants.NULL_NATURAL;
        public int fxResetFixingDays = 0;
        public Calendar fxResetFixingCalendar = new Calendar();
        public double fxBaseSpread = Constants.NULL_REAL;
        public double fxQuoteSpread = Constants.NULL_REAL;

        @Override
        public void validate() /* @ReadOnly */ {
            super.validate();
            QL.require(resettingLegIndex != Constants.NULL_NATURAL, "Resetting leg index cannot be null");
            QL.require(constantLegIndex != Constants.NULL_NATURAL, "Constant leg index cannot be null");
            if ( !(resettingLegIndex < legs.size()) ) {
                throw new LibraryException("Resetting leg index (" + resettingLegIndex + ") out of range");
            }
            if ( !(constantLegIndex < legs.size()) ) {
                throw new LibraryException("Constant leg index (" + constantLegIndex + ") out of range");
            }
            QL.require(resettingLegIndex != constantLegIndex, "Resetting leg and constant leg must be different");
            QL.require(fxBaseSpread != Constants.NULL_REAL, "FX-base spread cannot be null");
            QL.require(fxQuoteSpread != Constants.NULL_REAL, "FX-quote spread cannot be null");
        }
    }

    static public class ResultsImpl extends CrossCurrencySwap.ResultsImpl
            implements MtMCrossCurrencyBasisSwap.Results {

        public double fairFxBaseSpread = Constants.NULL_REAL;
        public double fairFxQuoteSpread = Constants.NULL_REAL;
        public double[] fxResetRates = new double[0];
        public double[] fxResetNotionals = new double[0];

        @Override
        public void reset() {
            super.reset();
            fairFxBaseSpread = Constants.NULL_REAL;
            fairFxQuoteSpread = Constants.NULL_REAL;
            fxResetRates = new double[0];
            fxResetNotionals = new double[0];
        }
    }

    static public abstract class EngineImpl
            extends GenericEngine< MtMCrossCurrencyBasisSwap.Arguments, MtMCrossCurrencyBasisSwap.Results > {

        protected EngineImpl() {
            super(new MtMCrossCurrencyBasisSwap.ArgumentsImpl(), new MtMCrossCurrencyBasisSwap.ResultsImpl());
        }
    }
}
