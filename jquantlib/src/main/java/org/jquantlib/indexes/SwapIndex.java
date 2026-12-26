package org.jquantlib.indexes;

import org.jquantlib.QL;
import org.jquantlib.currencies.Currency;
import org.jquantlib.daycounters.DayCounter;
import org.jquantlib.instruments.MakeVanillaSwap;
import org.jquantlib.instruments.VanillaSwap;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.BusinessDayConvention;
import org.jquantlib.time.Calendar;
import org.jquantlib.time.Date;
import org.jquantlib.time.Period;

/**
 * Base class for swap-rate indexes
 *
 * @author Richard Gomes
 */
public class SwapIndex extends InterestRateIndex {

    //
    // protected fields
    //

    protected Period tenor;
    protected IborIndex iborIndex;
    protected Period fixedLegTenor;
    protected BusinessDayConvention fixedLegConvention;
    protected boolean exogenousDiscount;
    protected Handle< YieldTermStructure > discount;

    // the last swap, so that a repeated fixing date does not build a new one
    private VanillaSwap lastSwap;
    private Date lastFixingDate = new Date();

    //
    // public constructors
    //

    public SwapIndex(final String familyName, final Period tenor, final /*@Natural*/ int settlementDays,
            final Currency currency, final Calendar calendar, final Period fixedLegTenor,
            final BusinessDayConvention fixedLegConvention, final DayCounter fixedLegDayCounter,
            final IborIndex iborIndex) {
        super(familyName, tenor, settlementDays, currency, calendar, fixedLegDayCounter);
        // The swap retains the supplied units even when the fixing name uses years
        // (QuantLib v1.44.1, swapindex.cpp:38-40 and interestrateindex.cpp:35-40).
        this.tenor = new Period(tenor.length(), tenor.units());
        this.iborIndex = iborIndex;
        this.fixedLegTenor = new Period(fixedLegTenor.length(), fixedLegTenor.units());
        this.fixedLegConvention = fixedLegConvention;

        this.exogenousDiscount = false;
        this.discount = new Handle< YieldTermStructure >();

        this.iborIndex.addObserver(this);
    }

    /** With a discount curve of its own, instead of the forwarding curve of the ibor index. */
    public SwapIndex(final String familyName, final Period tenor, final /*@Natural*/ int settlementDays,
            final Currency currency, final Calendar calendar, final Period fixedLegTenor,
            final BusinessDayConvention fixedLegConvention, final DayCounter fixedLegDayCounter,
            final IborIndex iborIndex, final Handle< YieldTermStructure > discountingTermStructure) {
        this(familyName, tenor, settlementDays, currency, calendar, fixedLegTenor, fixedLegConvention,
                fixedLegDayCounter, iborIndex);
        this.exogenousDiscount = true;
        this.discount = discountingTermStructure;

        this.discount.addObserver(this);
    }

    //
    // protected methods
    //

    @Override
    protected /*@Rate*/ double forecastFixing(final Date fixingDate) /* @ReadOnly */ {
        return underlyingSwap(fixingDate).fairRate();
    }

    //
    // public methods
    //

    public IborIndex iborIndex() /* @ReadOnly */ {
        return iborIndex;
    }

    public Period fixedLegTenor() /* @ReadOnly */ {
        return new Period(fixedLegTenor.length(), fixedLegTenor.units());
    }

    public BusinessDayConvention fixedLegConvention() /* @ReadOnly */ {
        return fixedLegConvention;
    }

    /** Whether the index has a discount curve of its own. */
    public boolean exogenousDiscount() /* @ReadOnly */ {
        return exogenousDiscount;
    }

    public Handle< YieldTermStructure > forwardingTermStructure() /* @ReadOnly */ {
        return iborIndex.termStructure();
    }

    /** The discount curve given to the index; empty if there was none. */
    public Handle< YieldTermStructure > discountingTermStructure() /* @ReadOnly */ {
        return discount;
    }

    /**
     * The swap whose fair rate is the fixing. Relinking the term structure of the index does not change a swap returned
     * before.
     */
    public VanillaSwap underlyingSwap(final Date fixingDate) /* @ReadOnly */ {
        QL.require(!fixingDate.isNull(), "null fixing date");

        if ( !lastFixingDate.eq(fixingDate) ) {
            final MakeVanillaSwap maker = new MakeVanillaSwap(tenor, iborIndex, 0.0)
                    .withEffectiveDate(valueDate(fixingDate)).withFixedLegCalendar(fixingCalendar())
                    .withFixedLegDayCount(dayCounter).withFixedLegTenor(fixedLegTenor())
                    .withFixedLegConvention(fixedLegConvention)
                    .withFixedLegTerminationDateConvention(fixedLegConvention);
            if ( exogenousDiscount ) {
                maker.withDiscountingTermStructure(discount);
            }
            lastSwap = maker.value();
            lastFixingDate = fixingDate.clone();
        }
        return lastSwap;
    }

    @Override
    public Date maturityDate(final Date valueDate) /* @ReadOnly */ {
        final Date fixDate = fixingDate(valueDate);
        return underlyingSwap(fixDate).maturityDate();
    }

    @Override
    public Handle< YieldTermStructure > termStructure() /* @ReadOnly */ {
        return iborIndex.termStructure();
    }

    /** Returns a copy of itself linked to a different forwarding curve. */
    public SwapIndex clone(final Handle< YieldTermStructure > forwarding) {
        return copy(tenor, iborIndex.clone(forwarding).currentLink(), exogenousDiscount, discount);
    }

    /** Returns a copy of itself linked to different curves. */
    public SwapIndex clone(final Handle< YieldTermStructure > forwarding,
            final Handle< YieldTermStructure > discounting) {
        return copy(tenor, iborIndex.clone(forwarding).currentLink(), true, discounting);
    }

    /** Returns a copy of itself with a different tenor. */
    public SwapIndex clone(final Period newTenor) {
        return copy(newTenor, iborIndex, exogenousDiscount, discount);
    }

    private SwapIndex copy(final Period newTenor, final IborIndex newIborIndex, final boolean withDiscount,
            final Handle< YieldTermStructure > newDiscount) {
        return withDiscount
                ? new SwapIndex(familyName(), newTenor, fixingDays(), currency, fixingCalendar(), fixedLegTenor,
                        fixedLegConvention, dayCounter, newIborIndex, newDiscount)
                : new SwapIndex(familyName(), newTenor, fixingDays(), currency, fixingCalendar(), fixedLegTenor,
                        fixedLegConvention, dayCounter, newIborIndex);
    }
}
