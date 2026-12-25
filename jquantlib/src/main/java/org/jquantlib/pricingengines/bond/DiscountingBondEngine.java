package org.jquantlib.pricingengines.bond;

import org.jquantlib.QL;
import org.jquantlib.Settings;
import org.jquantlib.cashflow.CashFlows;
import org.jquantlib.instruments.Bond;
import org.jquantlib.quotes.Handle;
import org.jquantlib.termstructures.YieldTermStructure;

public class DiscountingBondEngine extends Bond.EngineImpl {

    private final Handle< YieldTermStructure > discountCurve;
    private final Boolean includeSettlementDateFlows;

    /** An engine with an empty handle; it prices nothing. */
    public DiscountingBondEngine() {
        this(new Handle< YieldTermStructure >());
    }

    public DiscountingBondEngine(final Handle< YieldTermStructure > discountCurve) {
        this(discountCurve, null);
    }

    /**
     * @param includeSettlementDateFlows whether the NPV counts flows on the reference date of the curve; if null, the
     *                                   settings decide. The settlement value never counts flows on the settlement date.
     */
    public DiscountingBondEngine(final Handle< YieldTermStructure > discountCurve,
            final Boolean includeSettlementDateFlows) {
        this.discountCurve = discountCurve;
        this.includeSettlementDateFlows = includeSettlementDateFlows;
        this.discountCurve.addObserver(this);
    }

    @Override
    public void calculate() /* @ReadOnly */ {
        QL.require(!discountCurve.empty(), "discounting term structure handle is empty");

        final Bond.ArgumentsImpl a = (Bond.ArgumentsImpl) arguments_;
        final Bond.ResultsImpl r = (Bond.ResultsImpl) results_;
        final YieldTermStructure curve = discountCurve.currentLink();

        r.valuationDate = curve.referenceDate();
        final boolean includeRefDateFlows = includeSettlementDateFlows != null
                ? includeSettlementDateFlows
                : new Settings().includeReferenceDateEvents();
        r.value = CashFlows.npv(a.cashflows, curve, includeRefDateFlows, r.valuationDate, r.valuationDate);
        r.settlementValue = !includeRefDateFlows && r.valuationDate.equals(a.settlementDate)
                ? r.value
                : CashFlows.npv(a.cashflows, curve, false, a.settlementDate, a.settlementDate);
    }

    public Handle< YieldTermStructure > discountCurve() /* @ReadOnly */ {
        return discountCurve;
    }

}
