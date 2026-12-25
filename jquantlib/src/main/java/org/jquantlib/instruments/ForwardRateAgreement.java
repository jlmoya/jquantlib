/*
 Copyright (C) 2008 John Martin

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
 Copyright (C) 2006 Allen Kuo

 This file is part of QuantLib, a free-software/open-source library
 for financial quantitative analysts and developers - http://quantlib.org/

 QuantLib is free software: you can redistribute it and/or modify it
 under the terms of the QuantLib license.  You should have received a
 copy of the license along with this program; if not, please email
 <quantlib-dev@lists.sf.net>. The license is also available online at
 <http://quantlib.org/license.shtml>.

 This program is distributed in the hope that it will be useful, but WITHOUT
 ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 FOR A PARTICULAR PURPOSE.  See the license for more details.
 */

package org.jquantlib.instruments;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.SimpleEvent;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.indexes.IborIndex;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.termstructures.InterestRate;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Frequency;

/**
 * Forward rate agreement (FRA) class
 * <p>
 * 1. Unlike the forward contract conventions on carryable financial assets (stocks, bonds, commodities), the valueDate
 * for a FRA is taken to be the day when the forward loan or deposit begins and when full settlement takes place (based
 * on the NPV of the contract on that date). maturityDate is the date when the forward loan or deposit ends. In fact,
 * the FRA settles and expires on the valueDate, not on the (later) maturityDate. It follows that (maturityDate -
 * valueDate) is the tenor/term of the underlying loan or deposit
 * <p>
 * 2. Choose position type = Long for an "FRA purchase" (future long loan, short deposit [borrower])
 * <p>
 * 3. Choose position type = Short for an "FRA sale" (future short loan, long deposit [lender])
 * <p>
 * 4. If strike is given in the constructor, can calculate the NPV of the contract via NPV().
 * <p>
 * 5. If forward rate is desired/unknown, it can be obtained via forwardRate(). In this case, the strike variable in the
 * constructor is irrelevant and will be ignored.
 *
 * @author John Martin
 * @todo Add preconditions and tests
 * @todo Should put an instance of ForwardRateAgreement in the FraRateHelper to ensure consistency with the piecewise
 * yield curve.
 * @todo Differentiate between BBA (British)/AFB (French) [assumed here] and ABA (Australian) banker conventions in the
 * calculations.
 * @warning This class still needs to be rigorously tested
 * @category instruments
 */
public class ForwardRateAgreement extends Instrument {

    protected final Position fraType;
    /** The market forward rate. */
    protected InterestRate forwardRate;
    /** The contract rate. */
    protected final InterestRate strikeForwardRate;
    protected final double notional;
    protected final IborIndex index;
    protected final boolean useIndexedCoupon;
    protected final DayCounter dayCounter;
    protected final Calendar calendar;
    protected final BusinessDayConvention businessDayConvention;
    /** The date the underlying index starts accruing and the agreement is settled. */
    protected final Date valueDate;
    /** The maturity of the underlying index, not the date the agreement is settled. */
    protected final Date maturityDate;
    protected final Handle< YieldTermStructure > discountCurve;

    private double amount;

    /**
     * The forward rate will be forecast by the index. The value is discounted on the forwarding curve of the index.
     */
    public ForwardRateAgreement(final IborIndex index, final Date valueDate, final Position type,
            final double strikeForwardRate, final double notionalAmount) {
        this(index, valueDate, type, strikeForwardRate, notionalAmount, new Handle<>());
    }

    /**
     * The forward rate will be forecast by the index.
     */
    public ForwardRateAgreement(final IborIndex index, final Date valueDate, final Position type,
            final double strikeForwardRate, final double notionalAmount,
            final Handle< YieldTermStructure > discountCurve) {
        this(index, valueDate, index.maturityDate(valueDate), type, strikeForwardRate, notionalAmount, discountCurve,
                true);
    }

    /**
     * A par-rate approximation will be used: the forward rate is forecast from value date to maturity date by the
     * curve of the index. The value is discounted on the same curve.
     */
    public ForwardRateAgreement(final IborIndex index, final Date valueDate, final Date maturityDate,
            final Position type, final double strikeForwardRate, final double notionalAmount) {
        this(index, valueDate, maturityDate, type, strikeForwardRate, notionalAmount, new Handle<>());
    }

    /**
     * A par-rate approximation will be used: the forward rate is forecast from value date to maturity date by the
     * curve of the index.
     */
    public ForwardRateAgreement(final IborIndex index, final Date valueDate, final Date maturityDate,
            final Position type, final double strikeForwardRate, final double notionalAmount,
            final Handle< YieldTermStructure > discountCurve) {
        this(index, valueDate, maturityDate, type, strikeForwardRate, notionalAmount, discountCurve, false);
    }

    private ForwardRateAgreement(final IborIndex index, final Date valueDate, final Date maturityDate,
            final Position type, final double strikeForwardRate, final double notionalAmount,
            final Handle< YieldTermStructure > discountCurve, final boolean useIndexedCoupon) {
        this.fraType = type;
        this.notional = notionalAmount;
        this.index = index;
        this.useIndexedCoupon = useIndexedCoupon;
        this.dayCounter = index.dayCounter();
        this.calendar = index.fixingCalendar();
        this.businessDayConvention = index.businessDayConvention();
        this.valueDate = valueDate.clone();
        this.maturityDate = calendar.adjust(maturityDate, businessDayConvention);
        this.discountCurve = discountCurve;

        new Settings().evaluationDate().addObserver(this);
        discountCurve.addObserver(this);

        QL.require(notionalAmount > 0.0, "notionalAmount must be positive");
        QL.require(this.valueDate.lt(this.maturityDate), "valueDate must be earlier than maturityDate");

        this.strikeForwardRate = new InterestRate(strikeForwardRate, index.dayCounter(), Compounding.Simple,
                Frequency.Once);
        index.addObserver(this);
    }

    /** The agreement expires, and settles, on the value date. */
    @Override
    public boolean isExpired() {
        return new SimpleEvent(valueDate).hasOccurred();
    }

    /** The payoff on the value date. */
    public double amount() {
        calculate();
        return amount;
    }

    public Calendar calendar() {
        return calendar;
    }

    public BusinessDayConvention businessDayConvention() {
        return businessDayConvention;
    }

    public DayCounter dayCounter() {
        return dayCounter;
    }

    public Handle< YieldTermStructure > discountCurve() {
        return discountCurve;
    }

    public Date fixingDate() {
        return index.fixingDate(valueDate);
    }

    /** The forward rate of the period of the agreement. */
    public InterestRate forwardRate() {
        calculate();
        return forwardRate;
    }

    @Override
    protected void setupExpired() {
        super.setupExpired();
        calculateForwardRate();
    }

    @Override
    protected void performCalculations() {
        calculateAmount();
        final Handle< YieldTermStructure > discount =
                discountCurve.empty() ? index.termStructure() : discountCurve;
        NPV = amount * discount.currentLink().discount(valueDate);
    }

    private void calculateForwardRate() {
        final double rate;
        if ( useIndexedCoupon ) {
            rate = index.fixing(fixingDate());
        } else {
            // par coupon approximation
            final YieldTermStructure curve = index.termStructure().currentLink();
            rate = (curve.discount(valueDate) / curve.discount(maturityDate) - 1.0)
                    / index.dayCounter().yearFraction(valueDate, maturityDate);
        }
        forwardRate = new InterestRate(rate, index.dayCounter(), Compounding.Simple, Frequency.Once);
    }

    private void calculateAmount() {
        calculateForwardRate();
        final int sign = fraType == Position.Long ? 1 : -1;
        final double f = forwardRate.rate();
        final double k = strikeForwardRate.rate();
        final double t = forwardRate.dayCounter().yearFraction(valueDate, maturityDate);
        amount = notional * sign * (f - k) * t / (1.0 + f * t);
    }
}
