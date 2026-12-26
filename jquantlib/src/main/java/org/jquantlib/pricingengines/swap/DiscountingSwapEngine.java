package org.jquantlib.pricingengines.swap;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.cashflow.Leg;
import org.jquantlib.instruments.Swap;
import org.jquantlib.lang.exceptions.LibraryException;
import org.jquantlib.math.Constants;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;
import org.jquantlib.time.Date;
import org.jquantlib.time.Dates;
import org.jquantlib.util.DataFormatters;
import org.jquantlib.util.Observer;

public class DiscountingSwapEngine extends Swap.EngineImpl implements /* Swap.Engine, */ Observer {

    private final Handle< YieldTermStructure > discountCurve;
    private final Boolean includeSettlementDateFlows;
    private final Date settlementDate;
    private final Date npvDate;

    public DiscountingSwapEngine(final Handle< YieldTermStructure > discountCurve) /* @ReadOnly */ {
        this(discountCurve, null);
    }

    public DiscountingSwapEngine(final Handle< YieldTermStructure > discountCurve,
            final Boolean includeSettlementDateFlows) /* @ReadOnly */ {
        this(discountCurve, includeSettlementDateFlows, new Date(), new Date());
    }

    /**
     * @param includeSettlementDateFlows whether flows on the settlement date count; {@code null} leaves it to
     *                                   {@link Settings#includeReferenceDateEvents()}
     * @param settlementDate             flows before this date do not count; a null date means the start of the curve
     * @param npvDate                    the date the npv refers to; a null date means the start of the curve
     */
    public DiscountingSwapEngine(final Handle< YieldTermStructure > discountCurve,
            final Boolean includeSettlementDateFlows, final Date settlementDate, final Date npvDate) /* @ReadOnly */ {
        this.discountCurve = discountCurve;
        this.includeSettlementDateFlows = includeSettlementDateFlows;
        this.settlementDate = Dates.copy(settlementDate);
        this.npvDate = Dates.copy(npvDate);
        this.discountCurve.addObserver(this);
    }

    public DiscountingSwapEngine() {
        this(new Handle<YieldTermStructure>(), (Boolean) null, new Date(), new Date());
    }

    public DiscountingSwapEngine(final Handle< YieldTermStructure > discountCurve,
            final Boolean includeSettlementDateFlows, final Date settlementDate) {
        this(discountCurve, includeSettlementDateFlows, settlementDate, new Date());
    }

    public Handle< YieldTermStructure > discountCurve() /* @ReadOnly */ {
        return discountCurve;
    }

    @Override
    public void calculate() /* @ReadOnly */ {
        QL.require(!discountCurve.empty(), "discounting term structure handle is empty");

        final Swap.ArgumentsImpl a = (Swap.ArgumentsImpl) arguments_;
        final Swap.ResultsImpl r = (Swap.ResultsImpl) results_;
        r.value = 0.0;
        r.errorEstimate = Constants.NULL_REAL;

        final YieldTermStructure curve = discountCurve.currentLink();
        final Date refDate = curve.referenceDate();

        final Date settlement;
        if ( settlementDate == null || settlementDate.isNull() ) {
            settlement = refDate;
        } else {
            QL.require(settlementDate.ge(refDate), "settlement date (" + settlementDate
                    + ") before discount curve reference date (" + refDate + ")");
            settlement = settlementDate;
        }

        if ( npvDate == null || npvDate.isNull() ) {
            r.valuationDate = refDate;
        } else {
            QL.require(npvDate.ge(refDate),
                    "npv date (" + npvDate + ") before discount curve reference date (" + refDate + ")");
            r.valuationDate = npvDate.clone();
        }
        r.npvDateDiscount = curve.discount(r.valuationDate);

        final int n = a.legs.size();
        r.legNPV = new double[n];
        r.legBPS = new double[n];
        r.startDiscounts = new double[n];
        r.endDiscounts = new double[n];

        final boolean includeRefDateFlows = includeSettlementDateFlows != null
                ? includeSettlementDateFlows
                : new Settings().includeReferenceDateEvents();

        final CashFlows cf = CashFlows.getInstance();
        for ( int i = 0; i < n; ++i ) {
            try {
                final Leg leg = a.legs.get(i);
                final double[] npvbps = CashFlows.npvbps(leg, curve, includeRefDateFlows, settlement,
                        r.valuationDate);
                r.legNPV[i] = npvbps[0] * a.payer[i];
                r.legBPS[i] = npvbps[1] * a.payer[i];

                r.startDiscounts[i] = Constants.NULL_REAL;
                r.endDiscounts[i] = Constants.NULL_REAL;
                if ( !leg.isEmpty() ) {
                    final Date d1 = cf.startDate(leg);
                    if ( d1.ge(refDate) ) {
                        r.startDiscounts[i] = curve.discount(d1);
                    }
                    final Date d2 = cf.maturityDate(leg);
                    if ( d2.ge(refDate) ) {
                        r.endDiscounts[i] = curve.discount(d2);
                    }
                }
            } catch ( final RuntimeException e ) {
                throw new LibraryException(DataFormatters.ordinal(i + 1) + " leg: " + e.getMessage(), e);
            }
            r.value += r.legNPV[i];
        }
    }

}
