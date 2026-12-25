/*
 Copyright (C) 2008 Srinivas Hasti, Daniel Kong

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
 Copyright (C) 2004 Jeff Yu
 Copyright (C) 2004 M-Dimension Consulting Inc.
 Copyright (C) 2005, 2006, 2007 StatPro Italia srl
 Copyright (C) 2007, 2008 Ferdinando Ametrano
 Copyright (C) 2007 Chiara Fornarola
 Copyright (C) 2008 Simon Ibbotson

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
import org.jquantlib.cashflow.*;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.math.Closeness;
import org.jquantlib.math.Constants;
import org.jquantlib.pricingengines.GenericEngine;
import org.jquantlib.pricingengines.PricingEngine;
import org.jquantlib.pricingengines.bond.BondFunctions;
import org.jquantlib.termstructures.Compounding;
import org.jquantlib.time.*;
import org.jquantlib.util.Observer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Base bond class
 *
 * Derived classes must fill the uninitialized data members. Warning: Most methods assume that the cash flows are stored
 * sorted by date, the redemption(s) being after any cash flow at the same date. In particular, if there's one single
 * redemption, it must be the last cash flow,
 *
 * @author Srinivas Hasti
 * @author Daniel Kong
 * @author Ueli Hofstetter
 * @author Zahid Hussain
 * @category instruments
 *
 * Tests: price/yield calculations are cross-checked for consistency and
 * against known good values via the test-suite ports.
 *
 */
@SuppressWarnings("deprecation")
public class Bond extends Instrument {

    protected /*Natural*/ int settlementDays_;
    protected Calendar calendar_;
    protected List< Date > notionalSchedule_;
    protected List< Double > notionals_;
    protected Leg cashflows_; // all cashflows
    protected Leg redemptions_; // the redemptions

    protected Date maturityDate_;
    protected Date issueDate_;
    protected /*Real*/ double settlementValue_;

    /**
     * Constructor for amortizing or non-amortizing bonds. Redemptions and maturity are calculated from the coupon data,
     * if available. Therefore, redemptions must not be included in the passed cash flows.
     *
     * @param settlementDays
     * @param calendar
     * @param issueDate
     * @param coupons
     */
    public Bond(final /* @Natural */int settlementDays, final Calendar calendar, final Date issueDate,
            final Leg coupons) {

        this.settlementDays_ = settlementDays;
        this.calendar_ = calendar;
        this.cashflows_ = (Leg) coupons.clone();
        this.issueDate_ = issueDate.clone();
        this.maturityDate_ = new Date();
        this.notionals_ = new ArrayList<>();
        this.notionalSchedule_ = new ArrayList<>();
        this.redemptions_ = new Leg();

        if ( !coupons.isEmpty() ) {
            Collections.sort(cashflows_, new EarlierThanCashFlowComparator());
            checkIssueDate();
            maturityDate_ = coupons.last().date();
            addRedemptionsToCashflows();
        }

        registerWithCashFlows();
    }

    /** Copy; as with the copy constructor of C++, that of a derived class is a plain bond with the same cash flows. */
    public Bond(final Bond bond) {
        settlementDays_ = bond.settlementDays_;
        calendar_ = bond.calendar_;
        notionalSchedule_ = new ArrayList<>(bond.notionalSchedule_);
        notionals_ = new ArrayList<>(bond.notionals_);
        cashflows_ = (Leg) bond.cashflows_.clone();
        redemptions_ = (Leg) bond.redemptions_.clone();
        maturityDate_ = bond.maturityDate_.clone();
        issueDate_ = bond.issueDate_.clone();
        setPricingEngine(bond.engine);
        registerWithCashFlows();
    }

    private void checkIssueDate() {
        QL.require(issueDate_.isNull() || issueDate_.lt(cashflows_.first().date()),
                "issue date (" + issueDate_ + ") must be earlier than first payment date ("
                        + cashflows_.first().date() + ")");
    }

    private void registerWithCashFlows() {
        for ( final CashFlow cf : cashflows_ ) {
            cf.addObserver(this);
        }
    }

    public Bond(final /* @Natural */int settlementDays, final Calendar calendar) {
        this(settlementDays, calendar, new Date(), new Leg());
    }

    public Bond(final /* @Natural */int settlementDays, final Calendar calendar, final Date issueDate) {
        this(settlementDays, calendar, issueDate, new Leg());
    }

    /**
     * Old constructor for non amortizing bonds. /* Warning: The last passed cash flow must be the bond redemption. No
     * other cash flow can have a date later than the redemption date.
     *
     * @param settlementDays
     * @param calendar
     * @param faceAmount
     * @param maturityDate
     * @param issueDate
     * @param cashflows
     */
    public Bond(final /* @Natural */int settlementDays, final Calendar calendar, final /* @Real */double faceAmount,
            final Date maturityDate, final Date issueDate, final Leg cashflows) {

        this.settlementDays_ = settlementDays;
        this.calendar_ = calendar;
        this.cashflows_ = (Leg) cashflows.clone();
        this.maturityDate_ = maturityDate.clone();
        this.issueDate_ = issueDate.clone();

        this.notionalSchedule_ = new ArrayList<>();
        this.notionals_ = new ArrayList<>();
        this.redemptions_ = new Leg();

        if ( !cashflows.isEmpty() ) {
            // the redemption stays the last one
            Collections.sort(cashflows_.subList(0, cashflows_.size() - 1), new EarlierThanCashFlowComparator());
            if ( maturityDate_.isNull() ) {
                maturityDate_ = CashFlows.maturityDate(cashflows);
            }
            checkIssueDate();

            notionalSchedule_.add(new Date());
            notionals_.add(faceAmount);

            notionalSchedule_.add(maturityDate_.clone());
            notionals_.add(0.0);

            redemptions_.add(cashflows.last());
        }

        registerWithCashFlows();
    }

    protected Bond(final /* @Natural */int settlementDays, final Calendar calendar, final /* @Real */double faceAmount,
            final Date maturityDate) {
        this(settlementDays, calendar, faceAmount, maturityDate, new Date(), new Leg());
    }

    protected Bond(final /* @Natural */int settlementDays, final Calendar calendar, final /* @Real */double faceAmount,
            final Date maturityDate, final Date issueDate) {
        this(settlementDays, calendar, faceAmount, maturityDate, issueDate, new Leg());
    }

    public  /*Natural*/ int settlementDays() {
        return settlementDays_;
    }

    public Calendar calendar() {
        return calendar_;
    }

    public /*Real*/ double faceAmount() {
        return notionals_.get(0);
    }

    public List< Double > notionals() {
        return notionals_;
    }

    public Leg cashflows() {
        return cashflows_;
    }

    public Leg redemptions() {
        return redemptions_;
    }

    public Date startDate() {
        return BondFunctions.startDate(this);
    }

    public Date maturityDate() {
        return !maturityDate_.isNull() ? maturityDate_ : BondFunctions.maturityDate(this);
    }

    public Date issueDate() {
        return issueDate_;
    }

    /** Note: new Date() as default argument. */
    public /* @Real */double notional() {
        return notional(new Date());
    }

    /** The notional at a date; a redemption on that date has already been paid. */
    public/* @Real */double notional(Date date) {
        if ( date.isNull() ) {
            date = settlementDate();
        }
        // the first date is null
        for ( int i = 1; i < notionalSchedule_.size(); ++i ) {
            if ( date.lt(notionalSchedule_.get(i)) ) {
                return notionals_.get(i - 1);
            }
        }
        // on or after the last redemption
        return 0.0;
    }

    public boolean isTradable() {
        return isTradable(new Date());
    }

    public boolean isTradable(final Date date) {
        return BondFunctions.isTradable(this, date);
    }

    public CashFlow redemption() {
        QL.require(redemptions_.size() == 1, "multiple redemption cash flows given");
        return redemptions_.last();
    }

    public Date settlementDate() {
        return settlementDate(new Date());
    }

    public Date settlementDate(final Date date) {
        final Date d = date.isNull() ? new Settings().evaluationDate() : date;

        // usually, the settlement is at T+n...
        final Date settlement = calendar_.advance(d, settlementDays_, TimeUnit.Days);

        // ...but the bond won't be traded until the issue date (if given.)
        return issueDate_.isNull() ? settlement : Date.max(settlement, issueDate_.clone());
    }

    /**
     * Theoretical clean price. The default bond settlement is used for calculation. Warning: the theoretical price
     * calculated from a flat term structure might differ slightly from the price calculated from the corresponding
     * yield by means of the other overload of this function. If the price from a constant yield is desired, it is
     * advisable to use such other overload.
     *
     * @return The clean price of this bond.
     */
    public double cleanPrice() {
        return dirtyPrice() - accruedAmount(settlementDate());
    }

    /**
     * Theoretical dirty price. The default bond settlement is used for calculation. Warning: the theoretical price
     * calculated from a flat term structure might differ slightly from the price calculated from the corresponding
     * yield by means of the other overload of this function. If the price from a constant yield is desired, it is
     * advisable to use such other overload.
     *
     * @return The dirty price of this bond.
     */
    public double dirtyPrice() {
        final double currentNotional = notional(settlementDate());
        return currentNotional == 0.0 ? 0.0 : settlementValue() * 100.0 / currentNotional;
    }

    /**
     * Theoretical settlement value. The default bond settlement date is used for calculation.
     *
     * @return The theoretical settlement value.
     */
    public /* @Real */double settlementValue() {
        calculate();
        QL.require(settlementValue_ != Constants.NULL_REAL, "settlement value not provided");
        return settlementValue_;
    }

    /**
     * Settlement value as a function of the clean price.The default bond settlement date is used for calculation.
     *
     * @param cleanPrice
     * @return settlementValue
     */
    public/* @Real */double settlementValue(final /* @Real */double cleanPrice) {

        final double dirtyPrice = cleanPrice + accruedAmount(settlementDate());
        return dirtyPrice / 100.0 * notional(settlementDate());
    }

    /**
     * Theoretical bond yield. The default bond settlement and the theoretical price of the given type are used.
     */
    public/* @Rate */double yield(final DayCounter dc, final Compounding comp, final Frequency freq,
            final /* Real */double accuracy, final /* Size */int maxEvaluations, final double guess,
            final Price.Type priceType) {
        if ( notional(settlementDate()) == 0.0 ) {
            return 0.0;
        }
        final Price price = new Price(priceType == Price.Type.Clean ? cleanPrice() : dirtyPrice(), priceType);
        return BondFunctions.yield(this, price, dc, comp, freq, settlementDate(), accuracy, maxEvaluations, guess);
    }

    public double yield(final DayCounter dc, final Compounding comp, final Frequency freq, final double accuracy) {
        return this.yield(dc, comp, freq, accuracy, 100, 0.05, Price.Type.Clean);
    }

    public double yield(final DayCounter dc, final Compounding comp, final Frequency freq, final double accuracy,
            final int maxEvaluations, final double guess) {
        return this.yield(dc, comp, freq, accuracy, maxEvaluations, guess, Price.Type.Clean);
    }

    public/* @Rate */double yield(final DayCounter dc, final Compounding comp, final Frequency freq,
            final /* Real */double accuracy, final /* Size */int maxEvaluations) {
        return this.yield(dc, comp, freq, accuracy, maxEvaluations, 0.05, Price.Type.Clean);
    }

    public/* @Rate */double yield(final DayCounter dc, final Compounding comp, final Frequency freq) {
        return this.yield(dc, comp, freq, 1.0e-8, 100);
    }

    /** Clean price given a yield and settlement date. The default bond settlement is used if no date is given. */
    public/* @Real */double cleanPrice(final /* @Rate */double yield, final DayCounter dc, final Compounding comp,
            final Frequency freq, final Date settlementDate) {
        return BondFunctions.cleanPrice(this, yield, dc, comp, freq, settlementDate);
    }

    public/* @Real */double cleanPrice(final /* @Rate */double yield, final DayCounter dc, final Compounding comp,
            final Frequency freq) {
        return cleanPrice(yield, dc, comp, freq, new Date());
    }

    /** Dirty price given a yield and settlement date. The default bond settlement is used if no date is given. */
    public/* @Real */double dirtyPrice(final /* @Rate */double yield, final DayCounter dc, final Compounding comp,
            final Frequency freq, final Date settlementDate) {
        if ( notional(settlementDate) == 0.0 ) {
            return 0.0;
        }
        return BondFunctions.cleanPrice(this, yield, dc, comp, freq, settlementDate) + accruedAmount(settlementDate);
    }

    public/* @Real */double dirtyPrice(final /* @Rate */double yield, final DayCounter dc, final Compounding comp,
            final Frequency freq) {
        return dirtyPrice(yield, dc, comp, freq, new Date());
    }

    /** Yield given a price and settlement date. The default bond settlement is used if no date is given. */
    public/* @Real */double yield(final Price price, final DayCounter dc, final Compounding comp,
            final Frequency freq, final Date settlementDate, final /* @Real */ double accuracy,
            final /* @Size */ int maxEvaluations, final double guess) {
        if ( notional(settlementDate) == 0.0 ) {
            return 0.0;
        }
        return BondFunctions.yield(this, price, dc, comp, freq, settlementDate, accuracy, maxEvaluations, guess);
    }

    public double yield(final Price price, final DayCounter dc, final Compounding comp, final Frequency freq) {
        return this.yield(price, dc, comp, freq, new Date(), 1.0e-8, 100, 0.05);
    }

    public double yield(final Price price, final DayCounter dc, final Compounding comp, final Frequency freq,
            final Date settlementDate) {
        return this.yield(price, dc, comp, freq, settlementDate, 1.0e-8, 100, 0.05);
    }

    public double yield(final Price price, final DayCounter dc, final Compounding comp, final Frequency freq,
            final Date settlementDate, final double accuracy) {
        return this.yield(price, dc, comp, freq, settlementDate, accuracy, 100, 0.05);
    }

    public double yield(final Price price, final DayCounter dc, final Compounding comp, final Frequency freq,
            final Date settlementDate, final double accuracy, final int maxEvaluations) {
        return this.yield(price, dc, comp, freq, settlementDate, accuracy, maxEvaluations, 0.05);
    }

    /** The yield for a clean price. */
    public/* @Real */double yield(final /* @Real */ double cleanPrice, final DayCounter dc, final Compounding comp,
            final Frequency freq, final Date settlementDate, final /* @Real */ double accuracy,
            final /* @Size */ int maxEvaluations) {
        return this.yield(new Price(cleanPrice, Price.Type.Clean), dc, comp, freq, settlementDate, accuracy,
                maxEvaluations, 0.05);
    }

    public/* @Real */double yield(final /* @Real */double cleanPrice, final DayCounter dc, final Compounding comp,
            final Frequency freq) {
        return this.yield(cleanPrice, dc, comp, freq, new Date(), 1.0e-8, 100);
    }

    public/* @Real */double yield(final /* @Real */double cleanPrice, final DayCounter dc, final Compounding comp,
            final Frequency freq, final Date settlementDate) {
        return this.yield(cleanPrice, dc, comp, freq, settlementDate, 1.0e-8, 100);
    }

    public/* @Real */double yield(final /* @Real */double cleanPrice, final DayCounter dc, final Compounding comp,
            final Frequency freq, final Date settlementDate, final /* @Real */double accuracy) {
        return this.yield(cleanPrice, dc, comp, freq, settlementDate, accuracy, 100);
    }

    public double accruedAmount() {
        return accruedAmount(new Date());
    }

    /** Accrued amount at a given date. The default bond settlement is used if no date is given. */
    public double accruedAmount(final Date settlement) {
        return notional(settlement) == 0.0 ? 0.0 : BondFunctions.accruedAmount(this, settlement);
    }

    @Override
    public boolean isExpired() {
        // the settings decide on the flows of the evaluation date
        return CashFlows.isExpired(cashflows_, null);
    }

    /**
     * Expected next coupon: depending on (the bond and) the given date the coupon can be historic, deterministic or
     * expected in a stochastic sense. When the bond settlement date is used the coupon is the already-fixed
     * not-yet-paid one. The current bond settlement is used if no date is given.
     */
    public /* @Rate */double nextCouponRate(final Date settlement) {
        return BondFunctions.nextCouponRate(this, settlement);
    }

    public  /* @Rate */double nextCouponRate() {
        return nextCouponRate(new Date());
    }

    /**
     * Previous coupon already paid at a given date. When the bond settlement date is used the coupon is the last paid
     * one. The current bond settlement is used if no date is given.
     */
    public /* @Rate */double previousCouponRate(final Date settlement) {
        return BondFunctions.previousCouponRate(this, settlement);
    }

    public /* @Rate */double previousCouponRate() {
        return previousCouponRate(new Date());
    }

    public Date nextCashFlowDate(final Date settlement) {
        return BondFunctions.nextCashFlowDate(this, settlement);
    }

    public Date nextCashFlowDate() {
        return nextCashFlowDate(new Date());
    }

    public Date previousCashFlowDate(final Date settlement) {
        return BondFunctions.previousCashFlowDate(this, settlement);
    }

    public Date previousCashFlowDate() {
        return previousCashFlowDate(new Date());
    }

    @Override
    public void deepUpdate() {
        for ( final CashFlow cf : cashflows_ ) {
            if ( cf instanceof final Observer o ) {
                o.deepUpdate();
            }
        }
        update();
    }

    @Override
    protected void setupExpired() {
        super.setupExpired();
        this.settlementValue_ = 0.0;
    }

    @Override
    protected void setupArguments(final PricingEngine.Arguments args) {
        QL.require(args instanceof Bond.ArgumentsImpl, "wrong argument type");
        final Bond.ArgumentsImpl arguments = (Bond.ArgumentsImpl) args;

        arguments.settlementDate = settlementDate();
        arguments.cashflows = (Leg) cashflows_.clone();
        arguments.calendar = calendar_;
    }

    @Override
    protected void fetchResults(final PricingEngine.Results r) {
        super.fetchResults(r);

        QL.ensure(r instanceof Bond.ResultsImpl, "wrong result type");
        final Bond.ResultsImpl results = (Bond.ResultsImpl) r;

        settlementValue_ = results.settlementValue;
    }

    /**
     * This method can be called by derived classes in order to build redemption payments from the existing cash flows.
     * It must be called after setting up the cashflows_ vector and will fill the notionalSchedule_, notionals_, and
     * redemptions_ data members. If given, the elements of the redemptions vector will multiply the amount of the
     * redemption cash flow. The elements will be taken in base 100, i.e., a redemption equal to 100 does not modify the
     * amount. The cashflows_ vector must contain at least one coupon and must be sorted by date.
     *
     * @param redemptions
     */
    protected void addRedemptionsToCashflows(final List< Double > redemptions) {
        // First, we gather the notional information from the cashflows
        calculateNotionalsFromCashflows();
        // Then, we create the redemptions based on the notional
        // information and we add them to the cashflows vector after
        // the coupons.
        redemptions_.clear();
        for ( int i = 1; i < notionalSchedule_.size(); ++i ) {
            final double R = i < redemptions.size()
                    ? redemptions.get(i)
                    : !redemptions.isEmpty() ? redemptions.get(redemptions.size() - 1) : 100.0;
            final double amount = (R / 100.0) * (notionals_.get(i - 1) - notionals_.get(i));
            final CashFlow redemption = i < notionalSchedule_.size() - 1
                    ? new AmortizingPayment(amount, notionalSchedule_.get(i))
                    : new Redemption(amount, notionalSchedule_.get(i));
            cashflows_.add(redemption);
            redemptions_.add(redemption);
        }
        // stable_sort now moves the redemptions to the right places
        // while ensuring that they follow coupons with the same date.
        // Java's Collections.sort is guaranteed stable (JDK contract),
        // equivalent to C++ std::stable_sort for our purposes.
        Collections.sort(cashflows_, new EarlierThanCashFlowComparator());
    }

    /*
     * Util methods
      @deprecated
     */
    protected void addRedemptionsToCashflows(final double redemption) {
        final List< Double > redemptions = new ArrayList<>();
        redemptions.add(redemption);
        addRedemptionsToCashflows(redemptions);
    }

    protected void addRedemptionsToCashflows(final double[] redemptionsArr) {
        final List< Double > redemptions = new ArrayList<>();
        for ( final double d : redemptionsArr )
            redemptions.add(new Double(d));

        addRedemptionsToCashflows(redemptions);
    }

    protected void addRedemptionsToCashflows() {
        addRedemptionsToCashflows(new ArrayList<>());
    }

    protected void calculateNotionalsFromCashflows() {
        notionalSchedule_.clear();
        notionals_.clear();
        Date lastPaymentDate = new Date();
        notionalSchedule_.add(new Date());
        for ( int i = 0; i < cashflows_.size(); ++i ) {
            final Object cfObj = cashflows_.get(i);
            final Coupon coupon = Coupon.class.isAssignableFrom(cfObj.getClass()) ? (Coupon) cfObj : null;
            if ( coupon == null ) {
                continue;
            }
            final double notional = coupon.nominal();
            // we add the notional only if it is the first one...
            if ( notionals_.isEmpty() ) {
                notionals_.add(coupon.nominal());
                lastPaymentDate = coupon.date().clone();
            } else if ( !Closeness.isClose(notional, notionals_.get(notionals_.size() - 1)) ) {
                // ...or if it has changed.
                // Phase 5d.5-Bonds-b align — C++ Bond::calculateNotionalsFromCashflows
                // (ql/instruments/bond.cpp:379-386) does NOT require monotonically
                // decreasing notionals; bonds with draw-down + amortization phases
                // (testAmortizingFixedRateBondWithDrawDown) legitimately have
                // increasing-then-decreasing notionals.  Pre-existing Java guard
                // was an inherited divergence; removed per ground-truth principle.
                notionals_.add(coupon.nominal());
                // in this case, we also add the last valid date for
                // the previous one...
                notionalSchedule_.add(lastPaymentDate);
                // ...and store the candidate for this one.
                lastPaymentDate = coupon.date().clone();
            } else {
                // otherwise, we just extend the valid range of dates
                // for the current notional.
                lastPaymentDate = coupon.date().clone();
            }
        }
        QL.require(!notionals_.isEmpty(), "no coupons provided");
        notionals_.add(0.0);
        notionalSchedule_.add(lastPaymentDate);
    }

    /**
     * This method can be called by derived classes in order to build a bond with a single redemption payment. It will
     * fill the notionalSchedule_, notionals_, and redemptions_ data members.
     *
     * @param notional
     * @param redemption
     * @param date
     */
    protected void setSingleRedemption(final /*Real */double notional, final /*Real */double redemption,
            final Date date) {
        setSingleRedemption(notional, new Redemption(notional * redemption / 100.0, date));
    }

    protected void setSingleRedemption(final /*Real */double notional, final CashFlow redemption) {
        notionals_.clear();
        notionalSchedule_.clear();
        redemptions_.clear();

        notionalSchedule_.add(new Date());
        notionals_.add(notional);

        notionalSchedule_.add(redemption.date());
        notionals_.add(0.0);

        cashflows_.add(redemption);
        redemptions_.add(redemption);
    }

    /**
     * basic bond arguments
     *
     * @author Richard Gomes
     */
    public interface Arguments extends Instrument.Arguments { /* marking interface */
    }

    //
    // inner interfaces
    //

    /**
     * basic bond results
     *
     * @author Richard Gomes
     */
    public interface Results extends Instrument.Results { /* marking interface */
    }

    /**
     * basic bond price engine
     *
     * @author Richard Gomes
     */
    public interface Engine extends PricingEngine, Observer { /* marking interface */
    }

    //
    // inner classes
    //

    /**
     * Bond price information. A price, clean or dirty, per 100 of the notional.
     */
    public static final class Price {

        private final double amount_;
        private final Type type_;
        /** Default-constructed price: invalid (no amount given). */
        public Price() {
            this.amount_ = Constants.NULL_REAL;
            this.type_ = Type.Clean;
        }

        public Price(final double amount, final Type type) {
            this.amount_ = amount;
            this.type_ = type;
        }

        public double amount() {
            QL.require(amount_ != Constants.NULL_REAL, "no amount given");
            return amount_;
        }

        public Type type() {
            return type_;
        }

        public boolean isValid() {
            return amount_ != Constants.NULL_REAL;
        }

        public enum Type {Dirty, Clean}
    }

    static public class ArgumentsImpl implements Bond.Arguments {

        public Date settlementDate;
        public Leg cashflows;
        public Calendar calendar;

        @Override
        public void validate() {
            QL.require(!settlementDate.isNull(), "no settlement date provided"); // QA:[RG]::verified 
            QL.require(!cashflows.isEmpty(), "no cash flow provided");
            for ( final CashFlow cf : cashflows ) {
                QL.require(cf != null, "null cash flow provided");
            }
        }
    }

    static public class ResultsImpl extends Instrument.ResultsImpl implements Bond.Results {

        public /*@Real*/ double settlementValue;

        @Override
        public void reset() {
            settlementValue = Constants.NULL_REAL;
            super.reset();
        }
    }

    /**
     * The pricing engine for bonds
     *
     * @author Richard Gomes
     */
    static public abstract class EngineImpl extends GenericEngine< Bond.Arguments, Bond.Results >
            implements Bond.Engine {

        protected EngineImpl() {
            super(new ArgumentsImpl(), new ResultsImpl());
        }

    }

}
